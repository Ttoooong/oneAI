package com.oneai.contract.openai;

import java.util.List;

/**
 * OpenAI 兼容接口的请求体（仅保留常用字段）。
 */
public final class OpenAiDtos {

    public record OpenAiMessage(String role, String content) {
    }

    public record OpenAiChatRequest(
            String model,
            List<OpenAiMessage> messages,
            Boolean stream,
            Double temperature,
            Integer max_tokens) {
    }

    private OpenAiDtos() {
    }
}
