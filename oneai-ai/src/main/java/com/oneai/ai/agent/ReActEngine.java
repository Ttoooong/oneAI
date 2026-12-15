package com.oneai.ai.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.ai.springai.SpringAiChatModel;
import com.oneai.common.error.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

/**
 * ReAct Agent 运行时。
 *
 * <p>循环语义：模型决策 → 若返回 tool_calls 则逐个执行并把结果回填 → 继续决策，直到模型给出最终回答。
 * 关闭 Spring AI 的内部工具执行，换取三件事：逐步轨迹、步数上限、超时与错误可回填。
 *
 * <p>工具失败不会中断整轮对话：错误文本会作为工具结果交给模型，由模型决定重试或换路，
 * 这也是 ReAct 相比"直接报错"更有价值的地方。
 */
public class ReActEngine {

    public static final int DEFAULT_MAX_STEPS = 6;
    public static final int MAX_STEPS_LIMIT = 12;
    private static final long DEFAULT_TIMEOUT_MILLIS = 60_000L;
    private static final int MAX_RESULT_CHARS = 4_000;

    private final org.springframework.ai.chat.model.ChatModel chatModel;
    private final ObjectMapper objectMapper;

    public ReActEngine(org.springframework.ai.chat.model.ChatModel chatModel, ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    /**
     * 一次 Agent 运行请求。
     *
     * @param messages      已组装好的上下文（system / history / user）
     * @param tools         本次可用工具
     * @param maxSteps      模型决策上限，1..12
     * @param timeoutMillis 整体超时，<=0 使用默认 60s
     * @param onStep        每步回调，用于 SSE 推送与持久化，可为 null
     */
    public record AgentRequest(List<ModelMessage> messages, List<ToolSpec> tools, int maxSteps,
                               long timeoutMillis, Consumer<AgentStep> onStep) {

        public static AgentRequest of(List<ModelMessage> messages, List<ToolSpec> tools) {
            return new AgentRequest(messages, tools, DEFAULT_MAX_STEPS, DEFAULT_TIMEOUT_MILLIS, null);
        }
    }

    public AgentResult run(AgentRequest request) {
        List<Message> conversation = new ArrayList<>(SpringAiChatModel.toSpringMessages(request.messages()));
        List<ToolSpec> tools = request.tools() == null ? List.of() : request.tools();
        int maxSteps = Math.max(1, Math.min(MAX_STEPS_LIMIT, request.maxSteps()));
        long timeout = request.timeoutMillis() <= 0 ? DEFAULT_TIMEOUT_MILLIS : request.timeoutMillis();
        long deadline = System.currentTimeMillis() + timeout;

        List<ToolCallback> callbacks = ToolCallbacks.from(tools, objectMapper);
        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .toolCallbacks(callbacks)
                .internalToolExecutionEnabled(false)
                .build();

        List<AgentStep> steps = new ArrayList<>();
        int promptTokens = 0;
        int completionTokens = 0;

        for (int turn = 1; turn <= maxSteps; turn++) {
            ensureNotTimeout(deadline);
            promptTokens += estimate(conversation);
            ChatResponse response = chatModel.call(new Prompt(conversation, options));
            if (response == null || response.getResult() == null
                    || response.getResult().getOutput() == null) {
                throw ApiException.upstream("模型返回空响应");
            }
            AssistantMessage assistant = response.getResult().getOutput();
            String thought = assistant.getText() == null ? "" : assistant.getText();
            completionTokens += TokenCounter.estimate(thought);

            if (!assistant.hasToolCalls()) {
                emit(steps, request.onStep(), new AgentStep(steps.size() + 1, "ANSWER",
                        truncate(thought, 500), null, null, truncate(thought, MAX_RESULT_CHARS), 0, true));
                return new AgentResult(thought, steps, promptTokens, completionTokens);
            }

            conversation.add(assistant);
            emit(steps, request.onStep(), new AgentStep(steps.size() + 1, "THOUGHT",
                    truncate(thought, 500), null, null, truncate(thought, 1_000), 0, true));

            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
            for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                ensureNotTimeout(deadline);
                long begin = System.currentTimeMillis();
                boolean ok = true;
                String result;
                try {
                    ToolSpec spec = find(tools, call.name());
                    if (spec == null) {
                        throw new IllegalArgumentException("未注册的工具：" + call.name());
                    }
                    result = spec.invoker().invoke(Arguments.parse(objectMapper, call.arguments()));
                    if (result == null) {
                        result = "";
                    }
                } catch (Exception ex) {
                    ok = false;
                    result = "工具执行失败：" + (ex.getMessage() == null
                            ? ex.getClass().getSimpleName() : ex.getMessage());
                }
                long cost = System.currentTimeMillis() - begin;
                emit(steps, request.onStep(), new AgentStep(steps.size() + 1, "TOOL_CALL", null,
                        call.name(), truncate(call.arguments(), 1_000),
                        truncate(result, MAX_RESULT_CHARS), cost, ok));
                responses.add(new ToolResponseMessage.ToolResponse(call.id(), call.name(),
                        truncate(result, MAX_RESULT_CHARS)));
            }
            conversation.add(ToolResponseMessage.builder().responses(responses).build());
        }
        throw ApiException.validation("超过最大工具调用步数：" + maxSteps);
    }

    private static void emit(List<AgentStep> steps, Consumer<AgentStep> listener, AgentStep step) {
        steps.add(step);
        if (listener != null) {
            listener.accept(step);
        }
    }

    private static ToolSpec find(List<ToolSpec> tools, String name) {
        return tools.stream().filter(tool -> tool.name().equals(name)).findFirst().orElse(null);
    }

    private static void ensureNotTimeout(long deadline) {
        if (System.currentTimeMillis() > deadline) {
            throw ApiException.upstream("Agent 执行超时");
        }
    }

    private static int estimate(List<Message> messages) {
        int total = 0;
        for (Message message : messages) {
            total += TokenCounter.estimate(message.getText());
        }
        return total;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
