package com.oneai.chat;

import com.oneai.ai.ModelMessage;
import com.oneai.contract.chat.ChatDtos.Citation;
import java.util.List;

/**
 * 一次对话请求的准备结果：检索到的引用、拼好的消息、消息 ID 与提示词用量。
 */
public record ChatPreparation(
        List<Citation> citations,
        List<ModelMessage> messages,
        String sessionId,
        String userMessageId,
        int promptTokens,
        /** 本次回答用到的本体依据，供前端展示并可回看推理轨迹。 */
        List<OntologyEvidence> ontologyEvidence) {
}
