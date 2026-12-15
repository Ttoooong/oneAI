package com.oneai.ai.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ModelMessage;
import com.oneai.common.error.ApiException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** ReAct 循环单测：不联网，用脚本化的模型桩验证步进、失败回填与预算。 */
class ReActEngineTest {

    private static final String SCHEMA = "{\"type\":\"object\",\"properties\":{\"text\":{\"type\":\"string\"}}}";

    @Test
    void 工具调用后返回最终答案并记录轨迹() {
        ScriptedChatModel model = new ScriptedChatModel(
                toolCall("我先查一下", "call-1", "echo", "{\"text\":\"hi\"}"),
                answer("完成"));
        ReActEngine engine = new ReActEngine(model, new ObjectMapper());
        List<AgentStep> emitted = new ArrayList<>();

        AgentResult result = engine.run(new ReActEngine.AgentRequest(
                List.of(ModelMessage.system("你是助手"), ModelMessage.user("帮我回显 hi")),
                List.of(new ToolSpec("echo", "回显文本", SCHEMA, "BUILTIN",
                        args -> "echo:" + args.get("text"))),
                6, 5_000, emitted::add));

        assertThat(result.output()).isEqualTo("完成");
        assertThat(result.steps()).extracting(AgentStep::type)
                .containsExactly("THOUGHT", "TOOL_CALL", "ANSWER");
        AgentStep toolStep = result.steps().get(1);
        assertThat(toolStep.toolName()).isEqualTo("echo");
        assertThat(toolStep.result()).isEqualTo("echo:hi");
        assertThat(toolStep.ok()).isTrue();
        assertThat(emitted).hasSize(3);
        assertThat(result.promptTokens()).isPositive();
    }

    @Test
    void 工具失败时把错误回填给模型而不是中断() {
        ScriptedChatModel model = new ScriptedChatModel(
                toolCall("查一下", "call-1", "broken", "{}"),
                answer("我换一种方式回答"));
        ReActEngine engine = new ReActEngine(model, new ObjectMapper());

        AgentResult result = engine.run(ReActEngine.AgentRequest.of(
                List.of(ModelMessage.user("问题")),
                List.of(new ToolSpec("broken", "总是失败", SCHEMA, "MCP", args -> {
                    throw new IllegalStateException("上游超时");
                }))));

        assertThat(result.output()).isEqualTo("我换一种方式回答");
        AgentStep failed = result.steps().get(1);
        assertThat(failed.ok()).isFalse();
        assertThat(failed.result()).contains("工具执行失败").contains("上游超时");
    }

    @Test
    void 未注册的工具按失败处理() {
        ScriptedChatModel model = new ScriptedChatModel(
                toolCall("", "call-1", "ghost", "{}"),
                answer("没有这个工具，我直接回答"));
        ReActEngine engine = new ReActEngine(model, new ObjectMapper());

        AgentResult result = engine.run(ReActEngine.AgentRequest.of(
                List.of(ModelMessage.user("问题")), List.of()));

        assertThat(result.steps().get(1).ok()).isFalse();
        assertThat(result.steps().get(1).result()).contains("未注册的工具");
        assertThat(result.output()).isEqualTo("没有这个工具，我直接回答");
    }

    @Test
    void 超过最大步数会抛错() {
        org.springframework.ai.chat.model.ChatModel model = new AlwaysToolCallChatModel();
        ReActEngine engine = new ReActEngine(model, new ObjectMapper());

        assertThatThrownBy(() -> engine.run(new ReActEngine.AgentRequest(
                List.of(ModelMessage.user("死循环")),
                List.of(new ToolSpec("echo", "回显", SCHEMA, "BUILTIN", args -> "ok")),
                2, 5_000, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("步数");
    }

    @Test
    void 工具参数非法时错误可回填() {
        ScriptedChatModel model = new ScriptedChatModel(
                toolCall("", "call-1", "echo", "not-json"),
                answer("参数有问题，我直接回答"));
        ReActEngine engine = new ReActEngine(model, new ObjectMapper());

        AgentResult result = engine.run(ReActEngine.AgentRequest.of(
                List.of(ModelMessage.user("问题")),
                List.of(new ToolSpec("echo", "回显", SCHEMA, "BUILTIN", args -> "ok"))));

        assertThat(result.steps().get(1).ok()).isFalse();
        assertThat(result.steps().get(1).result()).contains("合法 JSON");
    }

    private static AssistantMessage toolCall(String content, String id, String name, String arguments) {
        return AssistantMessage.builder()
                .content(content)
                .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", name, arguments)))
                .build();
    }

    private static AssistantMessage answer(String content) {
        return AssistantMessage.builder().content(content).build();
    }

    private static final class ScriptedChatModel implements org.springframework.ai.chat.model.ChatModel {

        private final Deque<AssistantMessage> script = new ArrayDeque<>();

        private ScriptedChatModel(AssistantMessage... messages) {
            script.addAll(List.of(messages));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            AssistantMessage message = script.poll();
            if (message == null) {
                throw new IllegalStateException("脚本已用完");
            }
            return new ChatResponse(List.of(new Generation(message)));
        }
    }

    private static final class AlwaysToolCallChatModel implements org.springframework.ai.chat.model.ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(
                    toolCall("继续调用", "call-x", "echo", "{}"))));
        }
    }
}
