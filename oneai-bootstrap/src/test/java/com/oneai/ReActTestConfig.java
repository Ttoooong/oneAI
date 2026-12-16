package com.oneai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.agent.ReActEngine;
import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 测试专用 ReAct 装配：用脚本化模型替代真实模型，让工具调用链路可以完全离线跑。
 *
 * <p>首次决策（上下文里还没有工具结果）返回一个"未注册工具"的 tool_call，
 * 之后返回最终答案。这样多个用例之间互不影响，不依赖调用计数。
 */
@TestConfiguration
public class ReActTestConfig {

    @Bean
    public org.springframework.ai.chat.model.ChatModel agentTestChatModel() {
        return new ScriptedChatModel();
    }

    @Bean
    public ReActEngine reActEngine(org.springframework.ai.chat.model.ChatModel agentTestChatModel,
                                   ObjectMapper objectMapper) {
        return new ReActEngine(agentTestChatModel, objectMapper);
    }

    static final class ScriptedChatModel implements org.springframework.ai.chat.model.ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            boolean hasToolResult = prompt.getInstructions().stream()
                    .anyMatch(message -> message instanceof ToolResponseMessage);
            if (!hasToolResult) {
                AssistantMessage message = AssistantMessage.builder()
                        .content("我先查一下")
                        .toolCalls(List.of(new AssistantMessage.ToolCall(
                                "call-1", "function", "missing_tool", "{}")))
                        .build();
                return new ChatResponse(List.of(new Generation(message)));
            }
            return new ChatResponse(List.of(new Generation(
                    AssistantMessage.builder().content("已处理完成").build())));
        }
    }
}
