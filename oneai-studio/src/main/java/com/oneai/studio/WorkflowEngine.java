package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.SearchHit;
import com.oneai.contract.studio.StudioDtos.WorkflowEdge;
import com.oneai.contract.studio.StudioDtos.WorkflowNode;
import com.oneai.contract.studio.StudioDtos.WorkflowRunView;
import com.oneai.contract.studio.StudioDtos.WorkflowStepView;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.FileEntity;
import com.oneai.dal.entity.WorkflowRunEntity;
import com.oneai.dal.repo.FileRepository;
import com.oneai.dal.repo.WorkflowRunRepository;
import com.oneai.kb.RetrievalService;
import com.oneai.kb.TextExtractor;
import com.oneai.storage.ObjectStorage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.oneai.ai.agent.AgentResult;
import com.oneai.ai.agent.ReActEngine;
import com.oneai.ai.agent.ToolSpec;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.CypherResponse;
import com.oneai.contract.graph.GraphDtos.EntityVectorResponse;
import com.oneai.contract.graph.GraphDtos.InstanceDto;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.graph.OntologyGraphService;
import com.oneai.graph.OntologyInstanceService;
import com.oneai.graph.OntologyTypeService;
import com.oneai.graph.OntologyVectorService;
import com.oneai.graph.cypher.Text2CypherService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 工作流执行引擎。
 *
 * <p>画布以「节点 + 边」描述，执行时从开始节点出发沿出边推进；带分支的节点（判断器、分类器、
 * 用户选择）只沿命中的出边继续。每个节点执行后把结果写入变量表，后续节点用
 * 节点ID.字段 的形式引用；另外支持 input、var.变量名、global.变量名 与循环内的 item。
 *
 * <p>刻意不加事务：一次运行可能包含模型生成、外部 HTTP 调用与代码执行，不能在执行期间占用数据库连接。
 */
@Service
public class WorkflowEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngine.class);

    private static final int MAX_STEPS = 200;
    private static final int NODE_TIMEOUT_SECONDS = 60;
    private static final int CODE_TIMEOUT_SECONDS = 5;
    private static final int MAX_HTTP_CHARS = 4000;
    private static final int MAX_TEXT_CHARS = 20000;
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.\\-]+)\\s*}}");

    private final AppService appService;
    private final RetrievalService retrievalService;
    private final ChatModel chatModel;
    private final McpService mcpService;
    private final PluginService pluginService;
    private final WorkflowRunRepository runRepository;
    private final FileRepository fileRepository;
    private final ObjectStorage objectStorage;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final JsSandbox codeSandbox;
    private final ToolRegistry toolRegistry;
    private final ObjectProvider<ReActEngine> reActEngineProvider;
    private final AgentRunService agentRunService;
    private final OntologyGraphService graphService;
    private final OntologyInstanceService graphInstanceService;
    private final OntologyTypeService graphTypeService;
    private final OntologyVectorService graphVectorService;
    private final Text2CypherService text2CypherService;

    public WorkflowEngine(AppService appService, RetrievalService retrievalService, ChatModel chatModel,
                          McpService mcpService, PluginService pluginService,
                          WorkflowRunRepository runRepository,
                          FileRepository fileRepository, ObjectStorage objectStorage,
                          ObjectMapper objectMapper, ToolRegistry toolRegistry,
                          ObjectProvider<ReActEngine> reActEngineProvider,
                          AgentRunService agentRunService,
                          OntologyGraphService graphService,
                          OntologyInstanceService graphInstanceService,
                          OntologyTypeService graphTypeService,
                          OntologyVectorService graphVectorService,
                          Text2CypherService text2CypherService) {
        this.appService = appService;
        this.retrievalService = retrievalService;
        this.chatModel = chatModel;
        this.mcpService = mcpService;
        this.pluginService = pluginService;
        this.runRepository = runRepository;
        this.fileRepository = fileRepository;
        this.objectStorage = objectStorage;
        this.objectMapper = objectMapper;
        this.toolRegistry = toolRegistry;
        this.reActEngineProvider = reActEngineProvider;
        this.agentRunService = agentRunService;
        this.graphService = graphService;
        this.graphInstanceService = graphInstanceService;
        this.graphTypeService = graphTypeService;
        this.graphVectorService = graphVectorService;
        this.text2CypherService = text2CypherService;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.codeSandbox = new JsSandbox(CODE_TIMEOUT_SECONDS * 1000L, MAX_TEXT_CHARS);
    }

    public WorkflowRunView run(String tenantId, String appId, String input) {
        return execute(tenantId, appId, input, null, Map.of(), 0);
    }

    /**
     * 断点重跑：复用历史输入，并把目标节点之前各节点的输出作为变量预置，
     * 从指定节点继续执行，避免重复消耗上游的模型与外部调用。
     */
    public WorkflowRunView replay(String tenantId, String appId, String runId, String fromNodeId) {
        WorkflowRunEntity previous = runRepository.findById(runId)
                .filter(entity -> entity.getTenantId().equals(tenantId) && entity.getAppId().equals(appId))
                .orElseThrow(() -> ApiException.notFound("运行记录不存在"));
        Map<String, String> seed = new LinkedHashMap<>();
        if (fromNodeId != null && !fromNodeId.isBlank()) {
            for (WorkflowStepView step : readSteps(previous.getSteps())) {
                seed.put(step.nodeId() + ".text", step.output());
                if (step.nodeId().equals(fromNodeId)) {
                    break;
                }
            }
        }
        return execute(tenantId, appId, previous.getInput(), fromNodeId, seed, 0);
    }

    private WorkflowRunView execute(String tenantId, String appId, String input, String startNodeId,
                                    Map<String, String> seedVars, int depth) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"WORKFLOW".equals(app.getType())) {
            throw ApiException.validation("该应用不是工作流类型");
        }
        Map<String, Object> config = appService.readJson(app.getConfig());
        List<WorkflowNode> nodes = nodes(config);
        List<WorkflowEdge> edges = edges(config);
        if (nodes.isEmpty()) {
            throw ApiException.validation("工作流还没有任何节点");
        }

        Instant startedAt = Instant.now();
        long begin = System.currentTimeMillis();
        String runInput = input == null ? "" : input;

        List<WorkflowStepView> steps = new ArrayList<>();
        Map<String, String> vars = new HashMap<>();
        vars.put("input", runInput);
        readAppVariables(config).forEach((key, value) -> vars.put("global." + key, value));
        vars.putAll(seedVars);

        Map<String, WorkflowNode> nodeById = new LinkedHashMap<>();
        nodes.forEach(node -> nodeById.put(node.id(), node));

        Deque<String> queue = new ArrayDeque<>();
        String startId = startNodeId != null && nodeById.containsKey(startNodeId)
                ? startNodeId
                : nodes.stream()
                .filter(node -> "START".equalsIgnoreCase(node.type()))
                .map(WorkflowNode::id)
                .findFirst()
                .orElse(nodes.get(0).id());
        queue.add(startId);

        Set<String> executed = new LinkedHashSet<>();
        String answer = null;
        String lastText = null;
        String error = null;
        int guard = 0;

        try {
            while (!queue.isEmpty()) {
                String nodeId = queue.poll();
                WorkflowNode node = nodeById.get(nodeId);
                if (node == null || !executed.add(nodeId) || "COMMENT".equalsIgnoreCase(node.type())) {
                    continue;
                }
                // 步数上限只统计真正执行的节点：
                // 之前对每次出队都计数，注释节点和重复边会白白消耗额度，
                // 正常的工作流也可能被误判成「存在环」。
                if (++guard > MAX_STEPS) {
                    throw ApiException.validation("工作流执行步数超过上限，请检查是否存在环");
                }
                long nodeBegin = System.currentTimeMillis();
                String nodeInput = describeInput(node, vars, runInput);
                NodeResult result;
                try {
                    result = executeNode(node, vars, runInput, tenantId, appId, config, depth);
                } catch (RuntimeException ex) {
                    // 失败的节点也要留痕：否则运行记录里只剩成功节点，
                    // 用户无法从步骤列表看出是哪个节点出的问题。
                    int cost = (int) (System.currentTimeMillis() - nodeBegin);
                    String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                    steps.add(new WorkflowStepView(node.id(), node.name(), node.type(), "FAILED",
                            truncate(nodeInput, 600), truncate(message, 4000), cost));
                    throw ex;
                }
                int cost = (int) (System.currentTimeMillis() - nodeBegin);
                steps.add(new WorkflowStepView(node.id(), node.name(), node.type(), "SUCCESS",
                        truncate(nodeInput, 600), truncate(result.output(), 4000), cost));

                vars.put(node.id() + ".text", result.output());
                result.vars().forEach((key, value) -> vars.put(node.id() + "." + key, value));
                vars.putAll(result.writes());
                if (!result.output().isBlank()) {
                    lastText = result.output();
                }
                if ("ANSWER".equalsIgnoreCase(node.type())) {
                    answer = result.output();
                }

                for (WorkflowEdge edge : edges) {
                    if (!edge.source().equals(node.id())) {
                        continue;
                    }
                    // 带分支的节点只沿命中分支继续；未声明句柄的边保持兼容，继续执行。
                    if (result.branch() != null && edge.sourceHandle() != null
                            && !edge.sourceHandle().equals(result.branch())) {
                        continue;
                    }
                    queue.add(edge.target());
                }
            }
        } catch (Exception ex) {
            error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            log.warn("workflow run failed app={}", appId, ex);
        }

        String output = answer != null ? answer : (lastText == null ? "" : lastText);
        int duration = (int) (System.currentTimeMillis() - begin);
        String status = error == null ? "SUCCESS" : "FAILED";

        WorkflowRunEntity entity = new WorkflowRunEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setAppId(appId);
        entity.setStatus(status);
        entity.setInput(truncate(runInput, 4000));
        entity.setOutput(truncate(output, 8000));
        entity.setSteps(writeSteps(steps));
        entity.setError(error == null ? null : truncate(error, 1000));
        entity.setStartedAt(startedAt);
        entity.setFinishedAt(Instant.now());
        entity.setDurationMs(duration);
        runRepository.save(entity);

        return new WorkflowRunView(entity.getId(), status, entity.getInput(), entity.getOutput(),
                steps, entity.getError(), duration, startedAt);
    }

    public List<WorkflowRunView> history(String tenantId, String appId) {
        return runRepository.findTop20ByTenantIdAndAppIdOrderByStartedAtDesc(tenantId, appId).stream()
                .map(entity -> new WorkflowRunView(entity.getId(), entity.getStatus(), entity.getInput(),
                        entity.getOutput(), readSteps(entity.getSteps()), entity.getError(),
                        entity.getDurationMs(), entity.getStartedAt()))
                .toList();
    }

    /**
     * 节点执行结果。{@code vars} 会写入 {@code 节点ID.字段}；
     * {@code writes} 直接写入全局变量表；{@code branch} 决定后续走哪条出边。
     */
    private record NodeResult(String output, Map<String, String> vars, Map<String, String> writes,
                              String branch) {

        static NodeResult of(String output) {
            return new NodeResult(output, Map.of(), Map.of(), null);
        }

        static NodeResult withVars(String output, Map<String, String> vars) {
            return new NodeResult(output, vars, Map.of(), null);
        }

        static NodeResult branch(String output, String branch) {
            return new NodeResult(output, Map.of(), Map.of(), branch);
        }
    }

    private NodeResult executeNode(WorkflowNode node, Map<String, String> vars, String input,
                                   String tenantId, String appId, Map<String, Object> appConfig, int depth) {
        Map<String, Object> cfg = node.config() == null ? Map.of() : node.config();
        String type = node.type() == null ? "TEXT" : node.type().toUpperCase();
        return switch (type) {
            case "START" -> NodeResult.of(input);
            case "COMMENT" -> NodeResult.of("");
            case "TEXT", "KB_CONCAT", "ANSWER" -> NodeResult.of(render(text(cfg, "template", "{{input}}"), vars));
            case "LLM" -> runLlm(cfg, vars, input);
            case "KB_SEARCH" -> runKnowledgeSearch(cfg, vars, input, tenantId);
            case "HTTP" -> runHttp(cfg, vars, input);
            case "TOOL" -> runTool(cfg, vars, tenantId);
            case "PLUGIN" -> runPlugin(cfg, vars, tenantId);
            case "SUBFLOW" -> runSubflow(cfg, vars, input, tenantId, depth);
            case "AGENT" -> runAgent(cfg, vars, tenantId, appId);
            case "READ_FILE" -> runReadFile(cfg, vars, tenantId);
            case "CODE" -> runCode(cfg, vars, input);
            case "VARIABLE_UPDATE" -> runVariableUpdate(cfg, vars);
            case "GLOBAL_VARIABLE" -> runGlobalVariable(cfg, vars);
            case "QUERY_EXTENSION" -> runQueryExtension(cfg, vars, input);
            case "CLASSIFY" -> runClassify(cfg, vars, input);
            case "EXTRACT" -> runExtract(cfg, vars, input);
            case "IF_ELSE", "CONDITION" -> runIfElse(cfg, vars, input);
            case "USER_SELECT" -> runUserSelect(cfg, vars, input);
            case "LOOP" -> runLoop(cfg, vars, input);
            case "PARALLEL" -> runParallel(cfg, vars, input);
            case "GRAPH_QUERY" -> runGraphQuery(cfg, vars, input, tenantId);
            case "GRAPH_UPSERT" -> runGraphUpsert(cfg, vars, tenantId);
            default -> throw ApiException.validation("不支持的节点类型：" + node.type());
        };
    }

    /** 插件节点：按参数渲染后调用 HTTP 插件。 */
    private NodeResult runPlugin(Map<String, Object> cfg, Map<String, String> vars, String tenantId) {
        String pluginId = text(cfg, "pluginId", "");
        if (pluginId.isBlank()) {
            throw ApiException.validation("插件节点需要选择插件");
        }
        Map<String, Object> arguments = parseArguments(render(text(cfg, "arguments", "{}"), vars));
        return NodeResult.of(pluginService.invoke(tenantId, pluginId, arguments).output());
    }

    /** 子流程节点：把另一个工作流当成可复用函数，最多嵌套 3 层防止递归失控。 */
    private NodeResult runSubflow(Map<String, Object> cfg, Map<String, String> vars, String input,
                                  String tenantId, int depth) {
        if (depth >= 3) {
            throw ApiException.validation("子流程嵌套超过 3 层，请检查是否存在递归调用");
        }
        String appId = text(cfg, "appId", "");
        if (appId.isBlank()) {
            throw ApiException.validation("子流程节点需要选择工作流应用");
        }
        String subInput = render(text(cfg, "input", "{{input}}"), vars);
        if (subInput.isBlank()) {
            subInput = input;
        }
        WorkflowRunView result = execute(tenantId, appId, subInput, null, Map.of(), depth + 1);
        if ("FAILED".equals(result.status())) {
            throw ApiException.validation("子流程执行失败：" + result.error());
        }
        return NodeResult.withVars(result.output(),
                Map.of("runId", result.id(), "status", result.status()));
    }

    private NodeResult runKnowledgeSearch(Map<String, Object> cfg, Map<String, String> vars, String input,
                                          String tenantId) {
        List<String> kbIds = stringList(cfg.get("kbIds"));
        if (kbIds.isEmpty()) {
            return NodeResult.of("（未绑定知识库，跳过检索）");
        }
        String query = render(text(cfg, "query", "{{input}}"), vars);
        if (query.isBlank()) {
            query = input;
        }
        int topK = number(cfg.get("topK"), 5);
        List<SearchHit> hits = retrievalService.search(tenantId, kbIds, query, topK);
        if (hits.isEmpty()) {
            return NodeResult.withVars("（未检索到相关资料）", Map.of("count", "0", "citations", "[]"));
        }
        StringBuilder context = new StringBuilder();
        StringBuilder citations = new StringBuilder("[");
        int index = 1;
        for (SearchHit hit : hits) {
            context.append("[资料").append(index).append("] 《").append(hit.documentName()).append("》\n")
                    .append(hit.content()).append("\n\n");
            if (index > 1) {
                citations.append(',');
            }
            citations.append("{\"documentName\":\"").append(escapeJson(hit.documentName()))
                    .append("\",\"score\":").append(hit.score()).append('}');
            index++;
        }
        citations.append(']');
        return NodeResult.withVars(context.toString().strip(),
                Map.of("count", String.valueOf(hits.size()), "citations", citations.toString()));
    }

    /**
     * 图谱查询节点：把本体检索接进工作流，三种模式覆盖"找相关资料 / 找出关系 / 直接问图"。
     *
     * <p>输出统一是可直接拼进提示词的文本，另外把结构化结果写进变量，
     * 方便后续节点用 {@code {{graph-1.facts}}} 之类的引用。</p>
     */
    private NodeResult runGraphQuery(Map<String, Object> cfg, Map<String, String> vars, String input,
                                     String tenantId) {
        String spaceId = render(text(cfg, "spaceId", ""), vars).trim();
        if (spaceId.isBlank()) {
            throw ApiException.validation("图谱查询节点需要选择本体空间");
        }
        String mode = text(cfg, "mode", "search").trim().toLowerCase();
        String query = render(text(cfg, "query", "{{input}}"), vars).trim();
        if (query.isBlank()) {
            query = input;
        }
        if (query.isBlank()) {
            return NodeResult.withVars("（查询语句为空）", Map.of("count", "0"));
        }
        int topK = Math.max(1, Math.min(20, number(cfg.get("topK"), 5)));
        int maxHops = Math.max(1, Math.min(5, number(cfg.get("maxHops"), 2)));
        int nodeLimit = Math.max(10, Math.min(200, number(cfg.get("nodeLimit"), 80)));

        return switch (mode) {
            case "expand" -> {
                var context = graphService.buildContext(tenantId, spaceId, query, maxHops, nodeLimit, "WORKFLOW");
                if (!context.hit()) {
                    yield NodeResult.withVars("（本体未命中相关实体）",
                            Map.of("count", "0", "facts", "[]", "nodes", "0"));
                }
                yield NodeResult.withVars(context.text(), Map.of(
                        "count", String.valueOf(context.facts().size()),
                        "facts", writeJsonQuietly(context.facts()),
                        "nodes", String.valueOf(context.slice().nodes().size()),
                        "seeds", writeJsonQuietly(context.seedTitles())));
            }
            case "cypher" -> {
                CypherResponse response = text2CypherService.ask(tenantId, spaceId, query, null, topK * 4);
                StringBuilder builder = new StringBuilder();
                builder.append("Cypher：").append(response.cypher()).append("\n");
                if (response.rows().isEmpty()) {
                    builder.append("（未查询到结果）");
                } else {
                    for (Map<String, Object> row : response.rows()) {
                        List<String> parts = new ArrayList<>();
                        row.forEach((key, value) -> parts.add(key + "=" + value));
                        builder.append("- ").append(String.join("，", parts)).append('\n');
                    }
                }
                yield NodeResult.withVars(builder.toString().strip(), Map.of(
                        "count", String.valueOf(response.count()),
                        "cypher", response.cypher(),
                        "rows", writeJsonQuietly(response.rows())));
            }
            default -> {
                EntityVectorResponse response = graphVectorService.search(tenantId, spaceId, query, null, topK);
                if (response.hits().isEmpty()) {
                    yield NodeResult.withVars("（本体未检索到相关实体）",
                            Map.of("count", "0", "hits", "[]"));
                }
                StringBuilder builder = new StringBuilder();
                for (var hit : response.hits()) {
                    builder.append("- ").append(hit.title())
                            .append("（").append(hit.typeDisplayName()).append("）")
                            .append(" 相似度 ").append(hit.score()).append('\n');
                }
                yield NodeResult.withVars(builder.toString().strip(), Map.of(
                        "count", String.valueOf(response.total()),
                        "indexed", String.valueOf(response.indexed()),
                        "hits", writeJsonQuietly(response.hits())));
            }
        };
    }

    /**
     * 图谱写入节点：把上游抽取结果落成实例，可选连带建一条关系。
     *
     * <p>重复写入按业务主键幂等：已存在就复用，不报错，便于工作流反复运行。</p>
     */
    private NodeResult runGraphUpsert(Map<String, Object> cfg, Map<String, String> vars, String tenantId) {
        String spaceId = render(text(cfg, "spaceId", ""), vars).trim();
        String typeApiName = render(text(cfg, "typeApiName", ""), vars).trim();
        if (spaceId.isBlank() || typeApiName.isBlank()) {
            throw ApiException.validation("图谱写入节点需要选择本体空间与对象类型");
        }
        OntologyTypeEntity type = graphTypeService.findByApiName(tenantId, spaceId, typeApiName)
                .orElseThrow(() -> ApiException.validation("对象类型不存在：" + typeApiName));

        String businessKey = render(text(cfg, "businessKey", ""), vars).trim();
        String title = render(text(cfg, "title", ""), vars).trim();
        if (businessKey.isBlank()) {
            businessKey = title;
        }
        if (businessKey.isBlank()) {
            throw ApiException.validation("图谱写入节点需要业务主键或标题");
        }
        if (title.isBlank()) {
            title = businessKey;
        }
        Map<String, Object> properties = parseArguments(render(text(cfg, "properties", "{}"), vars));

        InstanceDto instance = null;
        boolean created = false;
        for (InstanceDto candidate : graphInstanceService.listInstances(tenantId, spaceId, type.getId())) {
            if (businessKey.equals(candidate.businessKey())) {
                instance = candidate;
                break;
            }
        }
        if (instance == null) {
            instance = graphInstanceService.createInstance(tenantId, spaceId,
                    new CreateInstanceRequest(type.getId(), businessKey, title, properties), null);
            created = true;
        }

        StringBuilder output = new StringBuilder();
        output.append(created ? "新建实体：" : "复用实体：")
                .append(instance.title()).append("（").append(type.getDisplayName()).append("）");
        Map<String, String> resultVars = new LinkedHashMap<>();
        resultVars.put("instanceId", instance.id());
        resultVars.put("created", String.valueOf(created));

        String relationApiName = render(text(cfg, "relationApiName", ""), vars).trim();
        String targetTypeApiName = render(text(cfg, "targetTypeApiName", ""), vars).trim();
        String targetBusinessKey = render(text(cfg, "targetBusinessKey", ""), vars).trim();
        if (!relationApiName.isBlank() && !targetTypeApiName.isBlank() && !targetBusinessKey.isBlank()) {
            OntologyTypeEntity relation = graphTypeService.findByApiName(tenantId, spaceId, relationApiName)
                    .orElse(null);
            OntologyTypeEntity targetType = graphTypeService.findByApiName(tenantId, spaceId, targetTypeApiName)
                    .orElse(null);
            InstanceDto target = null;
            if (targetType != null) {
                for (InstanceDto candidate : graphInstanceService.listInstances(tenantId, spaceId,
                        targetType.getId())) {
                    if (targetBusinessKey.equals(candidate.businessKey())) {
                        target = candidate;
                        break;
                    }
                }
            }
            if (relation != null && target != null) {
                final String sourceId = instance.id();
                final String targetId = target.id();
                final String relationTypeId = relation.getId();
                boolean duplicated = graphInstanceService.listEdges(tenantId, spaceId, sourceId)
                        .stream()
                        .anyMatch(edge -> relationTypeId.equals(edge.relationTypeId())
                                && sourceId.equals(edge.fromId())
                                && targetId.equals(edge.toId()));
                if (duplicated) {
                    output.append("\n关系已存在：").append(instance.title())
                            .append(" —").append(relation.getDisplayName()).append("→ ")
                            .append(target.title());
                    resultVars.put("relation", relation.getApiName());
                    resultVars.put("targetId", target.id());
                    return NodeResult.withVars(output.toString(), resultVars);
                }
                try {
                    graphInstanceService.createEdge(tenantId, spaceId,
                            new CreateEdgeRequest(relation.getId(), instance.id(), target.id(), Map.of()), null);
                    output.append("\n新建关系：").append(instance.title())
                            .append(" —").append(relation.getDisplayName()).append("→ ")
                            .append(target.title());
                    resultVars.put("relation", relation.getApiName());
                    resultVars.put("targetId", target.id());
                } catch (ApiException e) {
                    output.append("\n关系已存在或不符合约束，已跳过：").append(e.getMessage());
                }
            } else {
                output.append("\n未找到关系类型或目标实例，跳过建关系");
            }
        }

        NodeResult nodeResult = NodeResult.withVars(output.toString(), resultVars);
        return nodeResult;
    }

    private String writeJsonQuietly(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    private NodeResult runLlm(Map<String, Object> cfg, Map<String, String> vars, String input) {        String system = render(text(cfg, "systemPrompt", ""), vars);
        String prompt = render(text(cfg, "prompt", "{{input}}"), vars);
        if (prompt.isBlank()) {
            prompt = input;
        }
        return NodeResult.of(complete(system, prompt));
    }

    private NodeResult runQueryExtension(Map<String, Object> cfg, Map<String, String> vars, String input) {
        List<String> extraQueries = new ArrayList<>();
        String question = render(text(cfg, "query", "{{input}}"), vars);
        if (question.isBlank()) {
            question = input;
        }
        int count = Math.max(1, Math.min(3, number(cfg.get("count"), 2)));
        for (int i = 0; i < count; i++) {
            String prompt = "请把下面的问题改写成另一种更利于检索的表述，只输出改写后的问题本身：\n" + question;
            String rewritten = complete("你是一名检索优化助手。", prompt).strip();
            if (!rewritten.isBlank()) {
                extraQueries.add(rewritten);
            }
        }
        String merged = String.join("\n", extraQueries);
        return NodeResult.withVars(merged, Map.of("count", String.valueOf(extraQueries.size())));
    }

    private NodeResult runClassify(Map<String, Object> cfg, Map<String, String> vars, String input) {
        List<Map<String, Object>> categories = mapList(cfg.get("categories"));
        if (categories.isEmpty()) {
            throw ApiException.validation("分类器至少需要一个类别");
        }
        // 只赋值一次，供下面的 lambda 捕获
        String rawQuery = render(text(cfg, "query", "{{input}}"), vars);
        final String query = rawQuery.isBlank() ? input : rawQuery;
        StringBuilder prompt = new StringBuilder("请把用户输入归到一个类别，仅输出类别 ID。\n类别：\n");
        for (Map<String, Object> category : categories) {
            prompt.append("- ").append(str(category.get("id"))).append("：")
                    .append(str(category.get("label")));
            if (!str(category.get("description")).isBlank()) {
                prompt.append("（").append(str(category.get("description"))).append("）");
            }
            prompt.append('\n');
        }
        prompt.append("\n用户输入：").append(query);
        String answer = complete("你是意图分类器，只输出类别 ID。", prompt.toString()).strip();

        String matched = categories.stream().map(category -> str(category.get("id")))
                .filter(answer::contains)
                .findFirst()
                .orElse(null);
        if (matched == null) {
            // 模型未给出明确 ID 时退化为关键词匹配，避免整条流程走空。
            matched = categories.stream()
                    .filter(category -> query.contains(str(category.get("label"))))
                    .map(category -> str(category.get("id")))
                    .findFirst()
                    .orElse(str(categories.get(0).get("id")));
        }
        // 输出统一为匹配到的类别 ID：模型原始回答可能是「类别 ID 是 A」这类自然语言，
        // 直接当成输出会让下游节点拿到一段散文而不是类别。
        return NodeResult.branch(matched, matched);
    }

    private NodeResult runExtract(Map<String, Object> cfg, Map<String, String> vars, String input) {
        String source = render(text(cfg, "source", "{{input}}"), vars);
        if (source.isBlank()) {
            source = input;
        }
        String fields = render(text(cfg, "fields", ""), vars).strip();
        if (fields.isBlank()) {
            throw ApiException.validation("内容提取节点需要填写要提取的字段");
        }
        String prompt = "从下面的文本中提取字段，输出严格 JSON，键为：%s。缺失的字段用空字符串。\n\n文本：\n%s"
                .formatted(fields, source);
        String answer = complete("你是结构化信息提取器，只输出 JSON。", prompt).strip();
        return NodeResult.withVars(answer, Map.of());
    }

    private NodeResult runIfElse(Map<String, Object> cfg, Map<String, String> vars, String input) {
        List<Map<String, Object>> conditions = mapList(cfg.get("conditions"));
        String logic = text(cfg, "logic", "and").toLowerCase();
        if (conditions.isEmpty()) {
            // 兼容只有单字段配置的旧节点
            Map<String, Object> single = new LinkedHashMap<>();
            single.put("field", cfg.get("field"));
            single.put("operator", cfg.get("operator"));
            single.put("value", cfg.get("value"));
            conditions = List.of(single);
        }
        boolean result = "or".equals(logic) ? false : true;
        for (Map<String, Object> condition : conditions) {
            boolean matched = evaluate(condition, vars, input);
            if ("or".equals(logic)) {
                result = result || matched;
            } else {
                result = result && matched;
            }
        }
        return NodeResult.branch(result ? "条件成立" : "条件不成立", result ? "true" : "false");
    }

    private boolean evaluate(Map<String, Object> condition, Map<String, String> vars, String input) {
        String field = str(condition.get("field")).strip();
        String left = field.isBlank() ? input : render("{{" + field + "}}", vars);
        String operator = str(condition.get("operator")).isBlank() ? "contains" : str(condition.get("operator"));
        String right = render(str(condition.get("value")), vars);
        return switch (operator) {
            case "equals" -> left.equals(right);
            case "notEquals" -> !left.equals(right);
            case "notEmpty" -> !left.isBlank();
            case "isEmpty" -> left.isBlank();
            case "greaterThan" -> toNumber(left) > toNumber(right);
            case "lessThan" -> toNumber(left) < toNumber(right);
            case "startsWith" -> left.startsWith(right);
            case "endsWith" -> left.endsWith(right);
            default -> !right.isBlank() && left.contains(right);
        };
    }

    private NodeResult runUserSelect(Map<String, Object> cfg, Map<String, String> vars, String input) {
        List<Map<String, Object>> options = mapList(cfg.get("options"));
        if (options.isEmpty()) {
            throw ApiException.validation("用户选择节点至少需要一个选项");
        }
        // 选中的类别只赋值一次，供下面的 lambda 捕获
        String rawSelected = input == null ? "" : input.strip();
        String parsedSelected = "";
        if (rawSelected.startsWith("{")) {
            try {
                parsedSelected = str(objectMapper.readValue(rawSelected, new TypeReference<Map<String, Object>>() {
                }).get("selected"));
            } catch (Exception ignored) {
                parsedSelected = "";
            }
        }
        if (parsedSelected.isBlank()) {
            parsedSelected = str(cfg.get("selected"));
        }
        if (parsedSelected.isBlank()) {
            parsedSelected = str(options.get(0).get("id"));
        }
        final String selected = parsedSelected;
        String label = options.stream()
                .filter(option -> selected.equals(str(option.get("id"))))
                .map(option -> str(option.get("label")))
                .findFirst()
                .orElse(selected);
        return NodeResult.branch(label, selected);
    }

    private NodeResult runLoop(Map<String, Object> cfg, Map<String, String> vars, String input) {
        String itemsRaw = render(text(cfg, "items", "{{input}}"), vars).strip();
        List<String> items = splitItems(itemsRaw);
        int max = Math.max(1, Math.min(50, number(cfg.get("maxIterations"), 20)));
        String template = text(cfg, "template", "{{item}}");
        List<String> results = new ArrayList<>();
        Map<String, String> scoped = new HashMap<>(vars);
        int index = 0;
        for (String item : items) {
            if (index++ >= max) {
                break;
            }
            scoped.put("item", item);
            scoped.put("index", String.valueOf(index));
            results.add(render(template, scoped));
        }
        return NodeResult.withVars(String.join("\n", results),
                Map.of("count", String.valueOf(results.size())));
    }

    private NodeResult runParallel(Map<String, Object> cfg, Map<String, String> vars, String input) {
        List<Map<String, Object>> branches = mapList(cfg.get("branches"));
        if (branches.isEmpty()) {
            return NodeResult.of(input);
        }
        // 分支之间互不依赖，用并行流同时执行，缩短整体耗时。
        // 单个分支失败不应拖垮其余分支：并行流里任一分支抛异常，
        // 整个 toList() 都会失败，已经成功的结果也拿不到。
        List<String> outputs = branches.parallelStream()
                .map(branch -> {
                    String prompt = render(str(branch.get("prompt")), vars);
                    if (prompt.isBlank()) {
                        prompt = input;
                    }
                    String system = render(str(branch.get("systemPrompt")), vars);
                    try {
                        return complete(system, prompt);
                    } catch (RuntimeException ex) {
                        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                        log.warn("并行分支执行失败：{}", message);
                        return "（分支执行失败：" + message + "）";
                    }
                })
                .toList();
        String merged = String.join("\n\n", outputs);
        // 每个分支的输出单独导出，下游节点可以分别引用
        Map<String, String> branchVars = new LinkedHashMap<>();
        for (int i = 0; i < outputs.size(); i++) {
            branchVars.put("branch" + i, outputs.get(i));
        }
        branchVars.put("count", String.valueOf(outputs.size()));
        return NodeResult.withVars(merged, branchVars);
    }

    private NodeResult runVariableUpdate(Map<String, Object> cfg, Map<String, String> vars) {
        String name = text(cfg, "name", "").strip();
        if (name.isBlank()) {
            throw ApiException.validation("变量更新节点需要填写变量名");
        }
        String value = render(text(cfg, "value", ""), vars);
        return new NodeResult(value, Map.of(), Map.of("var." + name, value), null);
    }

    private NodeResult runGlobalVariable(Map<String, Object> cfg, Map<String, String> vars) {
        String name = text(cfg, "name", "").strip();
        String value = vars.getOrDefault("global." + name, "");
        return NodeResult.of(value);
    }

    private NodeResult runReadFile(Map<String, Object> cfg, Map<String, String> vars, String tenantId) {
        String fileId = render(text(cfg, "fileId", ""), vars).strip();
        if (fileId.isBlank()) {
            throw ApiException.validation("读取文件节点需要填写文件 ID");
        }
        FileEntity file = fileRepository.findByIdAndTenantId(fileId, tenantId)
                .orElseThrow(() -> ApiException.notFound("文件不存在"));
        byte[] bytes = objectStorage.get(tenantId, file.getObjectKey());
        String content = TextExtractor.extract(file.getFilename(), file.getContentType(), bytes);
        int max = Math.max(200, Math.min(MAX_TEXT_CHARS, number(cfg.get("maxChars"), 4000)));
        return NodeResult.of(truncate(content, max));
    }

    private NodeResult runTool(Map<String, Object> cfg, Map<String, String> vars, String tenantId) {
        String serverId = text(cfg, "serverId", "");
        String toolName = text(cfg, "toolName", "");
        if (serverId.isBlank() || toolName.isBlank()) {
            throw ApiException.validation("工具节点需要选择 MCP 服务器与工具");
        }
        Map<String, Object> arguments = parseArguments(render(text(cfg, "arguments", "{}"), vars));
        return NodeResult.of(mcpService.callTool(tenantId, serverId, toolName, arguments).content());
    }

    /**
     * AGENT 节点：把 ReAct 循环作为可编排单元。
     *
     * <p>与独立 Agent 共用 {@link ToolRegistry} 与 {@link ReActEngine}，
     * 因此工具配置、步数与失败回填语义在两条入口上完全一致。
     */
    private NodeResult runAgent(Map<String, Object> cfg, Map<String, String> vars,
                                String tenantId, String appId) {
        ReActEngine engine = reActEngineProvider.getIfAvailable();
        if (engine == null) {
            throw ApiException.validation("AGENT 节点需要 oneai.ai.provider=spring-ai");
        }
        String message = render(text(cfg, "message", "{{input}}"), vars);
        String systemPrompt = render(text(cfg, "systemPrompt", "你是一个严谨的助手。"), vars);
        List<ToolSpec> tools = toolRegistry.forApp(tenantId, null,
                stringList(cfg.get("mcpServerIds")), stringList(cfg.get("skillIds")));
        String rawMaxSteps = str(cfg.get("maxSteps"));
        int maxSteps = rawMaxSteps.isBlank() ? ReActEngine.DEFAULT_MAX_STEPS : (int) toNumber(rawMaxSteps);
        long begin = System.currentTimeMillis();
        AgentResult result = engine.run(new ReActEngine.AgentRequest(
                List.of(ModelMessage.system(systemPrompt), ModelMessage.user(message)),
                tools, maxSteps, 120_000L, null));
        agentRunService.saveSuccess(tenantId, null, appId, message, result,
                System.currentTimeMillis() - begin);
        return NodeResult.of(result.output());
    }

    private Map<String, Object> parseArguments(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            throw ApiException.validation("工具参数不是合法 JSON：" + ex.getMessage());
        }
    }

    private NodeResult runHttp(Map<String, Object> cfg, Map<String, String> vars, String input) {
        String url = render(text(cfg, "url", ""), vars);
        if (url.isBlank()) {
            throw ApiException.validation("HTTP 节点缺少 URL");
        }
        String method = text(cfg, "method", "GET").toUpperCase();
        String body = render(text(cfg, "body", ""), vars);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(NODE_TIMEOUT_SECONDS));
            String headersJson = render(text(cfg, "headers", ""), vars).strip();
            if (!headersJson.isBlank()) {
                objectMapper.readValue(headersJson, new TypeReference<Map<String, Object>>() {
                }).forEach((key, value) -> builder.header(key, String.valueOf(value)));
            }
            if (body.isBlank() || "GET".equals(method)) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                if (!headersJson.toLowerCase().contains("content-type")) {
                    builder.header("Content-Type", "application/json");
                }
                builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            }
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return NodeResult.withVars(truncate(response.body(), MAX_HTTP_CHARS),
                    Map.of("status", String.valueOf(response.statusCode())));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("HTTP 节点被中断");
        } catch (Exception ex) {
            throw ApiException.upstream("HTTP 节点调用失败：" + ex.getMessage());
        }
    }

    /**
     * 代码运行：在受限沙箱里执行脚本，脚本需要用 return 返回结果。
     * 沙箱禁止访问任意 Java 类与文件系统，并硬限制执行时长。
     */
    private NodeResult runCode(Map<String, Object> cfg, Map<String, String> vars, String input) {
        String code = text(cfg, "code", "").strip();
        if (code.isBlank()) {
            return NodeResult.of(input);
        }
        Map<String, String> scope = new LinkedHashMap<>(vars);
        scope.put("input", input);
        Map<String, String> globals = new LinkedHashMap<>();
        globals.put("input", input);
        globals.put("varsJson", safeJson(scope));
        // 以逐个顶层变量名暴露，便于脚本直接引用
        scope.forEach((key, value) -> {
            if (key.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
                globals.put(key, value);
            }
        });
        JsSandbox.Result result = codeSandbox.evaluate(code, globals);
        if (result.timedOut()) {
            throw ApiException.upstream("代码执行超时（" + CODE_TIMEOUT_SECONDS + " 秒）");
        }
        return NodeResult.of(result.output());
    }

    private String safeJson(Map<String, String> scope) {
        try {
            return objectMapper.writeValueAsString(scope);
        } catch (Exception ex) {
            log.warn("代码节点变量序列化失败", ex);
            return "{}";
        }
    }

    private String complete(String system, String prompt) {
        List<ModelMessage> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) {
            messages.add(ModelMessage.system(system));
        }
        messages.add(ModelMessage.user(prompt));
        StringBuilder answer = new StringBuilder();
        chatModel.stream(messages, answer::append);
        return answer.toString();
    }

    private static String describeInput(WorkflowNode node, Map<String, String> vars, String input) {
        if (node.config() == null) {
            return input;
        }
        for (String key : List.of("prompt", "query", "template", "code", "url", "source")) {
            Object value = node.config().get(key);
            if (value instanceof String template && !template.isBlank()) {
                return render(template, vars);
            }
        }
        return input;
    }

    private static String render(String template, Map<String, String> vars) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String value = vars.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String text(Map<String, Object> cfg, String key, String fallback) {
        Object value = cfg.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int number(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static double toNumber(String value) {
        try {
            return Double.parseDouble(value == null ? "" : value.strip());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).filter(item -> !item.isBlank()).toList();
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> mapList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream()
                    .filter(item -> item instanceof Map)
                    .map(item -> (Map<String, Object>) item)
                    .collect(Collectors.toList());
        }
        return List.of();
    }

    private List<String> splitItems(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        if (raw.strip().startsWith("[")) {
            try {
                List<?> parsed = objectMapper.readValue(raw, new TypeReference<List<Object>>() {
                });
                return parsed.stream().map(String::valueOf).toList();
            } catch (Exception ignored) {
                // 解析失败时退化为按文本切分
            }
        }
        String[] parts = raw.split("\\r?\\n|,|，");
        List<String> items = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                items.add(part.strip());
            }
        }
        return items;
    }

    private static Map<String, String> readAppVariables(Map<String, Object> config) {
        Map<String, String> result = new LinkedHashMap<>();
        Object variables = config.get("variables");
        if (variables instanceof Map<?, ?> map) {
            map.forEach((key, value) -> result.put(String.valueOf(key),
                    value == null ? "" : String.valueOf(value)));
        }
        return result;
    }

    private static String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }

    @SuppressWarnings("unchecked")
    private static List<WorkflowNode> nodes(Map<String, Object> config) {
        Object graph = config.get("graph");
        if (!(graph instanceof Map<?, ?> map)) {
            return List.of();
        }
        Object nodes = ((Map<String, Object>) map).get("nodes");
        if (!(nodes instanceof List<?> list)) {
            return List.of();
        }
        List<WorkflowNode> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> node) {
                Map<String, Object> nodeMap = (Map<String, Object>) node;
                result.add(new WorkflowNode(
                        String.valueOf(nodeMap.getOrDefault("id", "")),
                        String.valueOf(nodeMap.getOrDefault("type", "TEXT")),
                        String.valueOf(nodeMap.getOrDefault("name", "节点")),
                        number(nodeMap.get("x"), 0),
                        number(nodeMap.get("y"), 0),
                        nodeMap.get("config") instanceof Map<?, ?> cfg ? (Map<String, Object>) cfg : Map.of()));
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static List<WorkflowEdge> edges(Map<String, Object> config) {
        Object graph = config.get("graph");
        if (!(graph instanceof Map<?, ?> map)) {
            return List.of();
        }
        Object edges = ((Map<String, Object>) map).get("edges");
        if (!(edges instanceof List<?> list)) {
            return List.of();
        }
        List<WorkflowEdge> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> edge) {
                Map<String, Object> edgeMap = (Map<String, Object>) edge;
                result.add(new WorkflowEdge(
                        String.valueOf(edgeMap.getOrDefault("id", "")),
                        String.valueOf(edgeMap.getOrDefault("source", "")),
                        String.valueOf(edgeMap.getOrDefault("target", "")),
                        edgeMap.get("sourceHandle") == null ? null : String.valueOf(edgeMap.get("sourceHandle"))));
            }
        }
        return result;
    }

    private String writeSteps(List<WorkflowStepView> steps) {
        try {
            return objectMapper.writeValueAsString(steps);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<WorkflowStepView> readSteps(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<WorkflowStepView>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}
