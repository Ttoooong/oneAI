package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.studio.StudioDtos.AgentChatMessage;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import com.oneai.contract.studio.StudioDtos.SkillParam;
import com.oneai.chat.ChatLogService;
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
    private static final Pattern PLUGIN_COMMAND =
            Pattern.compile("^/plugin\\s+([\\w.-]+)\\s*(\\{.*})?\\s*$", Pattern.DOTALL);

    private final AppService appService;
    private final RetrievalService retrieval;
    private final SkillRepository skillRepository;
    private final McpServerRepository mcpServerRepository;
    private final McpService mcpService;
    private final PluginService pluginService;
    private final ChatModel chatModel;
    private final UsageRecordRepository usageRepository;
    private final ChatLogService chatLogService;
    private final ObjectMapper objectMapper;

    public AgentChatService(AppService appService, RetrievalService retrieval,
                            SkillRepository skillRepository, McpServerRepository mcpServerRepository,
                            McpService mcpService, PluginService pluginService, ChatModel chatModel,
                            UsageRecordRepository usageRepository, ChatLogService chatLogService,
                            ObjectMapper objectMapper) {
        this.appService = appService;
        this.retrieval = retrieval;
        this.skillRepository = skillRepository;
        this.mcpServerRepository = mcpServerRepository;
        this.mcpService = mcpService;
        this.pluginService = pluginService;
        this.chatModel = chatModel;
        this.usageRepository = usageRepository;
        this.chatLogService = chatLogService;
        this.objectMapper = objectMapper;
    }

    public record Preparation(List<Citation> citations, List<ModelMessage> messages, int promptTokens,
                              String appId, String question) {
    }

    /** 流式回答结果：正文与对话日志 ID，后者用于前端提交点赞/点踩。 */
    public record Answer(String content, String logId) {
    }

    @Transactional(readOnly = true)
    public Preparation prepare(String tenantId, String appId, AgentChatRequest request) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"AGENT".equals(app.getType()) && !"CHAT".equals(app.getType())) {
            throw com.oneai.common.error.ApiException.validation("该应用不支持对话");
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
            messages.add(ModelMessage.system("可用工具（通过 /tool 工具名 {参数} 调用）：\n" + describeTools(tools)));
        }

        List<String> pluginIds = stringList(config.get("pluginIds"));
        if (!pluginIds.isEmpty()) {
            String described = pluginService.describePlugins(tenantId, pluginIds);
            if (!described.isBlank()) {
                messages.add(ModelMessage.system(
                        "可用插件（通过 /plugin 插件ID {JSON 参数} 调用）：\n" + described));
            }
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
                            .append("》\n").append(hit.content()).append("\n\n");
                }
                messages.add(ModelMessage.system("参考资料：\n" + context));
            }
        }

        Matcher matcher = TOOL_COMMAND.matcher(request.message().strip());
        if (matcher.matches() && !serverIds.isEmpty()) {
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

        Matcher pluginMatcher = PLUGIN_COMMAND.matcher(request.message().strip());
        if (pluginMatcher.matches() && !pluginIds.isEmpty()) {
            String pluginId = pluginMatcher.group(1);
            Map<String, Object> arguments = parseArguments(pluginMatcher.group(2));
            try {
                var result = pluginService.invoke(tenantId, pluginId, arguments);
                messages.add(ModelMessage.system("插件 " + pluginId + " 的执行结果：\n" + result.content()));
            } catch (Exception ex) {
                messages.add(ModelMessage.system("插件 " + pluginId + " 调用失败：" + ex.getMessage()));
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
        return new Preparation(citations, messages, promptTokens, app.getId(), request.message());
    }

    /** 与对话主链路一致：流式生成期间不持有事务。 */
    public Answer streamAnswer(String tenantId, String userId, Preparation preparation, String source,
                               String shareId, Consumer<String> onDelta) {
        StringBuilder answer = new StringBuilder();
        chatModel.stream(preparation.messages(), delta -> {
            answer.append(delta);
            onDelta.accept(delta);
        });
        String content = answer.toString();

        int completionTokens = TokenCounter.estimate(content);
        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("AGENT");
        usage.setModel(chatModel.name());
        usage.setPromptTokens(preparation.promptTokens());
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);

        String logId = chatLogService.record(tenantId, preparation.appId(), null, shareId, source, userId,
                preparation.question(), content, preparation.promptTokens(), completionTokens);
        return new Answer(content, logId);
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
