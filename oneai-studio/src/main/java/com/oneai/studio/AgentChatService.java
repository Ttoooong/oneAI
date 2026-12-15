package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.ai.agent.AgentResult;
import com.oneai.ai.agent.AgentStep;
import com.oneai.ai.agent.ReActEngine;
import com.oneai.ai.agent.ToolSpec;
import com.oneai.common.error.ApiException;
import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.studio.StudioDtos.AgentChatMessage;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import com.oneai.contract.studio.StudioDtos.SkillParam;
import com.oneai.contract.studio.StudioDtos.ToolView;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.McpServerEntity;
import com.oneai.dal.entity.SkillEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.McpServerRepository;
import com.oneai.dal.repo.SkillRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.kb.RetrievalService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agent 对话：把「系统提示 + 技能 + MCP 工具 + 知识库检索」组装成上下文后流式生成。
 *
 * <p>工具调用采用显式指令 {@code /tool 工具名 {JSON 参数}}，由服务端确定性地执行后把结果回填上下文。
 * 这样在当前模型能力下工具调用是真实可验证的，而不是依赖模型"猜测"要调用什么。
 */
@Service
public class AgentChatService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int HISTORY_LIMIT = 10;
    private static final Pattern TOOL_COMMAND =
            Pattern.compile("^/tool\\s+(?:(\\S+)/)?([\\w.-]+)\\s*(\\{.*})?\\s*$", Pattern.DOTALL);

    private final AppService appService;
    private final RetrievalService retrieval;
    private final SkillRepository skillRepository;
    private final McpServerRepository mcpServerRepository;
    private final McpService mcpService;
    private final ChatModel chatModel;
    private final UsageRecordRepository usageRepository;
    private final ObjectMapper objectMapper;
    private final ToolRegistry toolRegistry;
    private final ObjectProvider<ReActEngine> reActEngineProvider;
    private final AgentRunService agentRunService;

    public AgentChatService(AppService appService, RetrievalService retrieval,
                            SkillRepository skillRepository, McpServerRepository mcpServerRepository,
                            McpService mcpService, ChatModel chatModel,
                            UsageRecordRepository usageRepository, ObjectMapper objectMapper,
                            ToolRegistry toolRegistry, ObjectProvider<ReActEngine> reActEngineProvider,
                            AgentRunService agentRunService) {
        this.appService = appService;
        this.retrieval = retrieval;
        this.skillRepository = skillRepository;
        this.mcpServerRepository = mcpServerRepository;
        this.mcpService = mcpService;
        this.chatModel = chatModel;
        this.usageRepository = usageRepository;
        this.objectMapper = objectMapper;
        this.toolRegistry = toolRegistry;
        this.reActEngineProvider = reActEngineProvider;
        this.agentRunService = agentRunService;
    }

    /** 一次工具化 Agent 运行：准备上下文 + ReAct 轨迹 + 引用。 */
    public record AgentRun(String runId, Preparation preparation, AgentResult result) {
    }

    public record Preparation(List<Citation> citations, List<ModelMessage> messages, int promptTokens) {
    }

    @Transactional(readOnly = true)
    public Preparation prepare(String tenantId, String appId, AgentChatRequest request) {
        return prepare(tenantId, appId, request, false);
    }

    /**
     * 组装上下文。
     *
     * @param toolCalling true 表示走真实工具调用（ReAct），此时不再注入 {@code /tool} 指令；
     *                    false 保留旧的显式指令模式，保证未启用 Spring AI 时行为不变
     */
    @Transactional(readOnly = true)
    public Preparation prepare(String tenantId, String appId, AgentChatRequest request, boolean toolCalling) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"AGENT".equals(app.getType()) && !"CHAT".equals(app.getType())) {
            throw ApiException.validation("该应用不支持对话");
        }
        Map<String, Object> config = appService.readJson(app.getConfig());

        String systemPrompt = text(config.get("systemPrompt"), "你是 oneAI 的智能助手。");
        List<String> kbIds = request.knowledgeBaseIds() != null && !request.knowledgeBaseIds().isEmpty()
                ? request.knowledgeBaseIds()
                : stringList(config.get("knowledgeBaseIds"));
        List<String> skillIds = stringList(config.get("skillIds"));
        List<String> serverIds = stringList(config.get("mcpServerIds"));

        List<ModelMessage> messages = new ArrayList<>();
        messages.add(ModelMessage.system(systemPrompt));

        List<SkillEntity> skills = skillIds.isEmpty() ? List.of()
                : skillRepository.findByTenantIdAndIdIn(tenantId, skillIds);
        if (!skills.isEmpty()) {
            messages.add(ModelMessage.system("可用技能：\n" + describeSkills(skills)));
        }

        List<McpToolView> tools = new ArrayList<>();
        if (!serverIds.isEmpty()) {
            for (McpServerEntity server : mcpServerRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
                if (serverIds.contains(server.getId()) && server.isEnabled()) {
                    tools.addAll(readTools(server.getTools()));
                }
            }
        }
        if (!tools.isEmpty()) {
            messages.add(ModelMessage.system(toolCalling
                    ? "可用工具（需要时直接调用，参数必须符合 Schema，不要臆造）：\n" + describeTools(tools)
                    : "可用工具（通过 /tool 工具名 {参数} 调用）：\n" + describeTools(tools)));
        }

        List<Citation> citations = new ArrayList<>();
        if (!kbIds.isEmpty()) {
            var hits = retrieval.search(tenantId, kbIds, request.message(), DEFAULT_TOP_K);
            if (!hits.isEmpty()) {
                StringBuilder context = new StringBuilder();
                int index = 1;
                for (var hit : hits) {
                    citations.add(new Citation(hit.chunkId(), hit.documentId(), hit.documentName(),
                            snippet(hit.content()), hit.score()));
                    context.append("[资料").append(index++).append("] 《").append(hit.documentName())
                            .append("》\n").append(hit.content()).append("\n\n");
                }
                messages.add(ModelMessage.system("参考资料：\n" + context));
            }
        }

        Matcher matcher = TOOL_COMMAND.matcher(request.message().strip());
        if (!toolCalling && matcher.matches() && !serverIds.isEmpty()) {
            String serverId = matcher.group(1) == null ? serverIds.get(0) : matcher.group(1);
            String toolName = matcher.group(2);
            Map<String, Object> arguments = parseArguments(matcher.group(3));
            try {
                String result = mcpService.callTool(tenantId, serverId, toolName, arguments).content();
                messages.add(ModelMessage.system("工具 " + toolName + " 的执行结果：\n" + result));
            } catch (Exception ex) {
                messages.add(ModelMessage.system("工具 " + toolName + " 调用失败：" + ex.getMessage()));
            }
        }

        if (request.history() != null && !request.history().isEmpty()) {
            List<AgentChatMessage> history = request.history();
            int from = Math.max(0, history.size() - HISTORY_LIMIT);
            for (int i = from; i < history.size(); i++) {
                AgentChatMessage item = history.get(i);
                if (item.content() == null || item.content().isBlank()) {
                    continue;
                }
                messages.add(new ModelMessage("assistant".equals(item.role()) ? "assistant" : "user",
                        item.content()));
            }
        }
        messages.add(ModelMessage.user(request.message()));

        int promptTokens = messages.stream().mapToInt(message -> TokenCounter.estimate(message.content())).sum();
        return new Preparation(citations, messages, promptTokens);
    }

    /** 与对话主链路一致：流式生成期间不持有事务。 */
    public String streamAnswer(String tenantId, String userId, Preparation preparation, Consumer<String> onDelta) {
        StringBuilder answer = new StringBuilder();
        chatModel.stream(preparation.messages(), delta -> {
            answer.append(delta);
            onDelta.accept(delta);
        });
        String content = answer.toString();
        recordUsage(tenantId, userId, "AGENT", preparation.promptTokens(), TokenCounter.estimate(content));
        return content;
    }

    /** 是否启用了真实工具调用（Spring AI 提供方）。 */
    public boolean toolCallingAvailable() {
        return reActEngineProvider.getIfAvailable() != null;
    }

    /** 列出应用当前可用的工具，来源与 Schema 一并返回，便于控制台排查"模型为什么没调工具"。 */
    @Transactional(readOnly = true)
    public List<ToolView> listTools(String tenantId, String userId, String appId) {
        AppEntity app = appService.require(tenantId, appId);
        Map<String, Object> config = appService.readJson(app.getConfig());
        return toolRegistry.forApp(tenantId, userId,
                        stringList(config.get("mcpServerIds")), stringList(config.get("skillIds")))
                .stream()
                .map(tool -> new ToolView(tool.name(), tool.description(), tool.source(), tool.inputSchema()))
                .toList();
    }

    /**
     * 执行带工具的 Agent 运行：准备上下文 → ReAct 循环 → 落轨迹 → 记用量。
     *
     * <p>刻意不加事务：模型调用与工具调用可能持续较久，不能长时间占用数据库连接。
     *
     * @param onStep     每步回调，用于 SSE 推送
     * @param onPrepared 上下文就绪回调，用于先发 citations 再发 step
     */
    public AgentRun runWithTools(String tenantId, String userId, String appId, AgentChatRequest request,
                                 Consumer<AgentStep> onStep, Consumer<Preparation> onPrepared) {
        ReActEngine engine = reActEngineProvider.getIfAvailable();
        if (engine == null) {
            throw ApiException.validation("当前模型提供方未启用工具调用，请设置 oneai.ai.provider=spring-ai");
        }
        AppEntity app = appService.require(tenantId, appId);
        Map<String, Object> config = appService.readJson(app.getConfig());
        Preparation preparation = prepare(tenantId, appId, request, true);
        if (onPrepared != null) {
            onPrepared.accept(preparation);
        }
        List<ToolSpec> tools = toolRegistry.forApp(tenantId, userId,
                stringList(config.get("mcpServerIds")), stringList(config.get("skillIds")));

        List<AgentStep> collected = new ArrayList<>();
        long begin = System.currentTimeMillis();
        try {
            AgentResult result = engine.run(new ReActEngine.AgentRequest(
                    preparation.messages(), tools,
                    intValue(config.get("maxSteps"), ReActEngine.DEFAULT_MAX_STEPS),
                    longValue(config.get("timeoutMillis"), 60_000L),
                    step -> {
                        collected.add(step);
                        if (onStep != null) {
                            onStep.accept(step);
                        }
                    }));
            String runId = agentRunService.saveSuccess(tenantId, userId, appId, request.message(),
                    result, System.currentTimeMillis() - begin);
            recordUsage(tenantId, userId, "AGENT", result.promptTokens(), result.completionTokens());
            return new AgentRun(runId, preparation, result);
        } catch (RuntimeException ex) {
            agentRunService.saveFailure(tenantId, userId, appId, request.message(),
                    ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage(),
                    collected, System.currentTimeMillis() - begin);
            throw ex;
        }
    }

    private void recordUsage(String tenantId, String userId, String kind, int promptTokens,
                             int completionTokens) {
        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind(kind);
        usage.setModel(chatModel.name());
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);
    }

    private static int intValue(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static long longValue(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private String describeSkills(List<SkillEntity> skills) {
        StringBuilder sb = new StringBuilder();
        for (SkillEntity skill : skills) {
            sb.append("- ").append(skill.getName());
            if (skill.getDescription() != null && !skill.getDescription().isBlank()) {
                sb.append("：").append(skill.getDescription());
            }
            List<SkillParam> params = readParamsStatic(skill.getParams());            if (!params.isEmpty()) {
                sb.append("（参数：");
                for (int i = 0; i < params.size(); i++) {
                    if (i > 0) {
                        sb.append("、");
                    }
                    sb.append(params.get(i).name());
                }
                sb.append("）");
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String describeTools(List<McpToolView> tools) {
        StringBuilder sb = new StringBuilder();
        for (McpToolView tool : tools) {
            sb.append("- ").append(tool.name());
            if (tool.description() != null && !tool.description().isBlank()) {
                sb.append("：").append(tool.description());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private List<SkillParam> readParamsStatic(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<SkillParam>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<McpToolView> readTools(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<McpToolView>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private Map<String, Object> parseArguments(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).filter(item -> !item.isBlank()).toList();
        }
        return List.of();
    }

    private static String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private static String snippet(String content) {
        if (content == null) {
            return "";
        }
        return content.length() <= 120 ? content : content.substring(0, 120) + "...";
    }
}
