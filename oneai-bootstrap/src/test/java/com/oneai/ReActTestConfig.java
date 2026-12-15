package com.oneai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.agent.ReActEngine;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 测试专用 ReAct 装配：用脚本化模型替代真实模型，让工具调用链路可以完全离线跑。
 *
 * <p>第一次决策返回一个"未注册工具"的 tool_call（用于验证失败回填与轨迹落库），
 * 第二次决策返回最终答案。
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

        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public ChatResponse call(Prompt prompt) {
            if (calls.getAndIncrement() == 0) {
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
