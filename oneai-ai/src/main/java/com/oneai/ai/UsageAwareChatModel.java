package com.oneai.ai;

import java.util.List;

/**
 * 能返回上游真实用量的对话模型。
 *
 * <p>网关计费优先使用上游 usage；实现方拿不到时返回 {@code estimated=true}，由本地估算兜底。
 */
public interface UsageAwareChatModel extends ChatModel {

    Completion complete(List<ModelMessage> messages);

    record Completion(String content, int promptTokens, int completionTokens, boolean estimated) {
    }
}
