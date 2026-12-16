package com.oneai.studio;

import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.studio.StudioDtos.AgentChatRequest;
import com.oneai.dal.entity.AppEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

/**
 * 统一对话入口：门户里的任意应用（对话应用 / 工作流 / Agent）都用同一套事件序列。
 *
 * <p>事件序列与对话应用保持一致：
 * <pre>
 * citations → delta(可多次) → done
 * </pre>
 * 这样前端只需要一套渲染逻辑，不必按应用类型分叉。
 */
@Service
public class UnifiedChatService {

    private final AppService appService;
    private final AgentChatService agentChatService;
    private final WorkflowEngine workflowEngine;

    public UnifiedChatService(AppService appService, AgentChatService agentChatService,
                              WorkflowEngine workflowEngine) {
        this.appService = appService;
        this.agentChatService = agentChatService;
        this.workflowEngine = workflowEngine;
    }

    /** 应用类型。 */
    public static final String TYPE_WORKFLOW = "WORKFLOW";

    /**
     * 准备工作上下文。对话应用与 Agent 复用 {@link AgentChatService} 的组装逻辑；
     * 工作流没有"上下文"，直接进入执行。
     */
    public AgentChatService.Preparation prepare(String tenantId, String appId, AgentChatRequest request) {
        AppEntity app = appService.require(tenantId, appId);
        if (TYPE_WORKFLOW.equals(app.getType())) {
            throw com.oneai.common.error.ApiException.validation("工作流应用请直接执行");
        }
        return agentChatService.prepare(tenantId, appId, request);
    }

    /**
     * 执行工作流并把结果按增量回调出去。
     *
     * <p>工作流一次性产出，因此把最终结果拆成若干片段回调，
     * 让前端与对话应用拥有完全一致的流式观感。
     */
    public void streamWorkflow(String tenantId, String appId, AgentChatRequest request,
                               Consumer<Citation> onCitations, Consumer<String> onDelta) {
        var run = workflowEngine.run(tenantId, appId, request.message());
        if ("FAILED".equals(run.status())) {
            throw com.oneai.common.error.ApiException.upstream(
                    "工作流执行失败：" + (run.error() == null ? "未知原因" : run.error()));
        }
        collectCitations(run).forEach(onCitations);
        for (String piece : splitForStreaming(run.output())) {
            onDelta.accept(piece);
        }
    }

    /** 从运行步骤里提取知识库检索节点产出的引用。 */
    private List<Citation> collectCitations(com.oneai.contract.studio.StudioDtos.WorkflowRunView run) {
        List<Citation> citations = new ArrayList<>();
        if (run.steps() == null) {
            return citations;
        }
        for (var step : run.steps()) {
            if (!"KB_SEARCH".equalsIgnoreCase(step.type())) {
                continue;
            }
            String output = step.output() == null ? "" : step.output();
            // 检索节点输出形如 "[资料1]《文档名》\n内容"
            for (String line : output.split("\n")) {
                int start = line.indexOf("《");
                int end = line.indexOf("》");
                if (start < 0 || end <= start) {
                    continue;
                }
                citations.add(new Citation(step.nodeId(), step.nodeId(),
                        line.substring(start + 1, end), line, 0.0, null));
            }
        }
        return citations;
    }

    /** 把结果切成小片段，制造出与真实模型相近的增量观感。 */
    private List<String> splitForStreaming(String output) {
        List<String> pieces = new ArrayList<>();
        if (output == null || output.isEmpty()) {
            return pieces;
        }
        int size = Math.max(12, Math.min(60, output.length() / 4));
        for (int i = 0; i < output.length(); i += size) {
            pieces.add(output.substring(i, Math.min(output.length(), i + size)));
        }
        return pieces;
    }
}
