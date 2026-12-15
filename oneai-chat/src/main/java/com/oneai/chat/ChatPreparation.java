package com.oneai.chat;

import com.oneai.ai.ModelMessage;
import com.oneai.contract.chat.ChatDtos.Citation;
import java.util.List;

/**
 * 流式回答的准备结果：先向前端推送引用，再开始流式增量。
 */
public record ChatPreparation(
        List<Citation> citations,
        List<ModelMessage> messages,
        String sessionId,
        String userMessageId,
        int promptTokens,
        String question) {
}
