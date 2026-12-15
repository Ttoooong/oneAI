package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.studio.StudioDtos.AgentChatMessage;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import com.oneai.contract.studio.StudioDtos.SkillParam;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.FileEntity;
import com.oneai.dal.entity.McpServerEntity;
import com.oneai.dal.entity.PluginEntity;
import com.oneai.dal.entity.SkillEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.FileRepository;
import com.oneai.dal.repo.McpServerRepository;
import com.oneai.dal.repo.SkillRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.kb.RetrievalService;
import com.oneai.kb.TextExtractor;
import com.oneai.storage.ObjectStorage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agent 对话：把「系统提示 + 应用变量 + 技能 + 工具 + 知识库检索 + 上传文件」组装成上下文后流式生成。
 *
 * <p>工具调用有两种模式：
 * <ul>
 *   <li>MANUAL：显式指令 {@code /tool 工具名 {JSON}} 或 {@code /plugin 插件名 {JSON}}，执行确定性可验证；</li>
 *   <li>AUTO：先让模型输出一次工具计划 JSON，由服务端执行后再生成回答。</li>
 * </ul>
 */
@Service
public class AgentChatService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int HISTORY_LIMIT = 10;
    private static final int MAX_FILE_CHARS = 4000;
    private static final Pattern TOOL_COMMAND =
            Pattern.compile("^/tool\\s+(?:(\\S+)/)?([\\w.-]+)\\s*(\\{.*})?\\s*$", Pattern.DOTALL);
    private static final Pattern PLUGIN_COMMAND =
            Pattern.compile("^/plugin\\s+([\\w.\\u4e00-\\u9fa5-]+)\\s*(\\{.*})?\\s*$", Pattern.DOTALL);
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.\\-]+)\\s*}}");
    private static final Pattern JSON_OBJECT = Pattern.compile("\\{[\\s\\S]*}");

    private final AppService appService;
    private final RetrievalService retrieval;
    private final SkillRepository skillRepository;
    private final McpServerRepository mcpServerRepository;
    private final McpService mcpService;
    private final PluginService pluginService;
    private final ChatModel chatModel;
    private final UsageRecordRepository usageRepository;
    private final FileRepository fileRepository;
    private final ObjectStorage objectStorage;
    private final ObjectMapper objectMapper;

    public AgentChatService(AppService appService, RetrievalService retrieval,
                            SkillRepository skillRepository, McpServerRepository mcpServerRepository,
                            McpService mcpService, PluginService pluginService, ChatModel chatModel,
                            UsageRecordRepository usageRepository, FileRepository fileRepository,
                            ObjectStorage objectStorage, ObjectMapper objectMapper) {
        this.appService = appService;
        this.retrieval = retrieval;
        this.skillRepository = skillRepository;
        this.mcpServerRepository = mcpServerRepository;
        this.mcpService = mcpService;
        this.pluginService = pluginService;
        this.chatModel = chatModel;
        this.usageRepository = usageRepository;
        this.fileRepository = fileRepository;
        this.objectStorage = objectStorage;
        this.objectMapper = objectMapper;
    }

    public record Preparation(List<Citation> citations, List<ModelMessage> messages, int promptTokens) {
    }

    @Transactional(readOnly = true)
    public Preparation prepare(String tenantId, String appId, AgentChatRequest request) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"AGENT".equals(app.getType()) && !"CHAT".equals(app.getType())) {
            throw ApiException.validation("该应用不支持对话");
        }
        Map<String, Object> config = appService.readJson(app.getConfig());
        Map<String, String> variables = readVariables(config, request.variables());

        String systemPrompt = render(text(config.get("systemPrompt"), "你是 oneAI 的智能助手。"), variables);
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
        Map<String, String> toolServers = new LinkedHashMap<>();
        if (!serverIds.isEmpty()) {
            for (McpServerEntity server : mcpServerRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
                if (serverIds.contains(server.getId()) && server.isEnabled()) {
                    for (McpToolView tool : readTools(server.getTools())) {
                        tools.add(tool);
                        toolServers.putIfAbsent(tool.name(), server.getId());
                    }
                }
            }
        }
        if (!tools.isEmpty()) {
            messages.add(ModelMessage.system("可用工具（通过 /tool 工具名 {参数} 调用）：\n" + describeTools(tools)));
        }

        List<PluginEntity> plugins = pluginService.find(tenantId, stringList(config.get("pluginIds")));
        if (!plugins.isEmpty()) {
            messages.add(ModelMessage.system("可用插件（通过 /plugin 插件名 {参数} 调用）：\n"
                    + describePlugins(plugins)));
        }

        String fileContext = readFiles(tenantId, request.fileIds());
        if (!fileContext.isBlank()) {
            messages.add(ModelMessage.system("用户上传的文件内容：\n" + fileContext));
        }

        List<Citation> citations = new ArrayList<>();
        if (!kbIds.isEmpty()) {
            var hits = retrieval.search(tenantId, kbIds, request.message(), DEFAULT_TOP_K);
            if (!hits.isEmpty()) {
                StringBuilder context = new StringBuilder();
                int index = 1;
                for (var hit : hits) {
                    citations.add(new Citation(hit.chunkId(), hit.documentId(), hit.documentName(),
                            snippet(hit.content()), hit.score(), hit.pageNo()));
                    context.append("[资料").append(index++).append("] 《").append(hit.documentName())
                            .append(hit.pageNo() == null ? "" : "（第 " + hit.pageNo() + " 页）")
                            .append("》\n").append(hit.content()).append("\n\n");
                }
                messages.add(ModelMessage.system("参考资料：\n" + context));
            }
        }

        String message = request.message().strip();
        Matcher toolMatcher = TOOL_COMMAND.matcher(message);
        Matcher pluginMatcher = PLUGIN_COMMAND.matcher(message);
        if (toolMatcher.matches() && !serverIds.isEmpty()) {
            String serverId = toolMatcher.group(1) == null ? serverIds.get(0) : toolMatcher.group(1);
            String toolName = toolMatcher.group(2);
            messages.add(ModelMessage.system(executeMcpTool(tenantId, serverId, toolName,
                    parseArguments(toolMatcher.group(3)))));
        } else if (pluginMatcher.matches()) {
            messages.add(ModelMessage.system(executePlugin(tenantId, plugins, pluginMatcher.group(1),
                    parseArguments(pluginMatcher.group(2)))));
        } else if ("AUTO".equalsIgnoreCase(text(config.get("toolMode"), "MANUAL"))
                && (!tools.isEmpty() || !plugins.isEmpty())) {
            messages.add(ModelMessage.system(autoPlan(tenantId, tools, toolServers, plugins, message)));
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
        messages.add(ModelMessage.user(message));

        int promptTokens = messages.stream().mapToInt(modelMessage -> TokenCounter.estimate(modelMessage.content())).sum();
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

        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("AGENT");
        usage.setModel(chatModel.name());
        usage.setPromptTokens(preparation.promptTokens());
        usage.setCompletionTokens(TokenCounter.estimate(content));
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);
        return content;
    }

    private String executeMcpTool(String tenantId, String serverId, String toolName, Map<String, Object> arguments) {
        try {
            String result = mcpService.callTool(tenantId, serverId, toolName, arguments).content();
            return "工具 " + toolName + " 的执行结果：\n" + result;
        } catch (Exception ex) {
            return "工具 " + toolName + " 调用失败：" + ex.getMessage();
        }
    }

    private String executePlugin(String tenantId, List<PluginEntity> plugins, String name,
                                 Map<String, Object> arguments) {
        PluginEntity plugin = plugins.stream()
                .filter(item -> item.getName().equals(name) || item.getId().equals(name))
                .findFirst()
                .orElseGet(() -> {
                    try {
                        return pluginService.require(tenantId, name);
                    } catch (ApiException ex) {
                        return null;
                    }
                });
        if (plugin == null) {
            return "插件 " + name + " 不存在或未绑定到当前应用。";
        }
        try {
            var response = pluginService.invoke(plugin, arguments);
            return "插件 " + plugin.getName() + " 返回（HTTP " + response.status() + "）：\n" + response.output();
        } catch (Exception ex) {
            return "插件 " + plugin.getName() + " 调用失败：" + ex.getMessage();
        }
    }

    /**
     * 自主工具选择：让模型输出一次计划 JSON，服务端只执行一次，再把结果交给回答生成。
     * 单轮限制可避免模型反复调用工具造成超时与费用失控。
     */
    private String autoPlan(String tenantId, List<McpToolView> tools, Map<String, String> toolServers,
                            List<PluginEntity> plugins, String message) {
        StringBuilder prompt = new StringBuilder("""
                你是工具调度器。判断回答问题是否需要调用工具，只能调用一个。
                工具列表：
                """);
        for (McpToolView tool : tools) {
            prompt.append("- tool:").append(tool.name()).append('：')
                    .append(tool.description() == null ? "" : tool.description()).append('\n');
        }
        for (PluginEntity plugin : plugins) {
            prompt.append("- plugin:").append(plugin.getName()).append('：')
                    .append(plugin.getDescription() == null ? "" : plugin.getDescription()).append('\n');
        }
        prompt.append("""

                只输出 JSON，不要解释。格式：
                {"kind":"tool|plugin","name":"名称","arguments":{...}}
                不需要工具时输出 {"kind":"none"}。
                用户问题：""").append(message);

        StringBuilder plan = new StringBuilder();
        chatModel.stream(List.of(ModelMessage.system("你只输出 JSON。"), ModelMessage.user(prompt.toString())),
                plan::append);
        Matcher matcher = JSON_OBJECT.matcher(plan.toString());
        if (!matcher.find()) {
            return "工具计划解析失败，将直接回答。";
        }
        Map<String, Object> parsed;
        try {
            parsed = objectMapper.readValue(matcher.group(), new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            return "工具计划解析失败，将直接回答。";
        }
        String kind = text(parsed.get("kind"), "none");
        String name = text(parsed.get("name"), "");
        Map<String, Object> arguments = parsed.get("arguments") instanceof Map<?, ?> map
                ? toStringMap(map) : Map.of();
        if (name.isBlank() || "none".equalsIgnoreCase(kind)) {
            return "本轮无需调用工具。";
        }
        if ("tool".equalsIgnoreCase(kind)) {
            String serverId = toolServers.get(name);
            if (serverId == null) {
                return "模型选择的工具不可用：" + name;
            }
            return executeMcpTool(tenantId, serverId, name, arguments);
        }
        if ("plugin".equalsIgnoreCase(kind)) {
            return executePlugin(tenantId, plugins, name, arguments);
        }
        return "本轮无需调用工具。";
    }

    private String readFiles(String tenantId, List<String> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String fileId : fileIds) {
            FileEntity file = fileRepository.findByIdAndTenantId(fileId, tenantId).orElse(null);
            if (file == null) {
                continue;
            }
            try {
                byte[] bytes = objectStorage.get(tenantId, file.getObjectKey());
                String content = TextExtractor.extract(file.getFilename(), file.getContentType(), bytes);
                sb.append("《").append(file.getFilename()).append("》\n")
                        .append(content.length() <= MAX_FILE_CHARS ? content
                                : content.substring(0, MAX_FILE_CHARS) + "...")
                        .append("\n\n");
            } catch (Exception ex) {
                sb.append("《").append(file.getFilename()).append("》解析失败：")
                        .append(ex.getMessage()).append("\n\n");
            }
        }
        return sb.toString().strip();
    }

    /** 应用变量：支持 [{name,defaultValue}] 与 {name:value} 两种配置写法，请求参数优先。 */
    private static Map<String, String> readVariables(Map<String, Object> config, Map<String, String> overrides) {
        Map<String, String> result = new LinkedHashMap<>();
        Object raw = config.get("variables");
        if (raw instanceof Map<?, ?> map) {
            map.forEach((key, value) -> result.put(String.valueOf(key), value == null ? "" : String.valueOf(value)));
        } else if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> variable) {
                    String name = text(variable.get("name"), "");
                    if (!name.isBlank()) {
                        result.put(name, text(variable.get("defaultValue"), text(variable.get("value"), "")));
                    }
                }
            }
        }
        if (overrides != null) {
            overrides.forEach((key, value) -> {
                if (value != null) {
                    result.put(key, value);
                }
            });
        }
        return result;
    }

    private static String render(String template, Map<String, String> variables) {
        if (template == null || template.isEmpty() || variables.isEmpty()) {
            return template == null ? "" : template;
        }
        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String value = variables.get(matcher.group(1));
            matcher.appendReplacement(result, Matcher.quoteReplacement(value == null ? matcher.group() : value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private String describeSkills(List<SkillEntity> skills) {
        StringBuilder sb = new StringBuilder();
        for (SkillEntity skill : skills) {
            sb.append("- ").append(skill.getName());
            if (skill.getDescription() != null && !skill.getDescription().isBlank()) {
                sb.append("：").append(skill.getDescription());
            }
            List<SkillParam> params = readParamsStatic(skill.getParams());
            if (!params.isEmpty()) {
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

    private static String describePlugins(List<PluginEntity> plugins) {
        StringBuilder sb = new StringBuilder();
        for (PluginEntity plugin : plugins) {
            sb.append("- ").append(plugin.getName());
            if (plugin.getDescription() != null && !plugin.getDescription().isBlank()) {
                sb.append("：").append(plugin.getDescription());
            }
            sb.append("（").append(plugin.getMethod()).append(' ').append(plugin.getUrl()).append("）\n");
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

    private static Map<String, Object> toStringMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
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
