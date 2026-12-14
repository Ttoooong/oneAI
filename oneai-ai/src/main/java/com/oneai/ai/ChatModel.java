package com.oneai.ai;

import java.util.List;
import java.util.function.Consumer;

/**
 * 对话模型抽象。实现方负责流式增量输出。
 */
public interface ChatModel {

    String name();

    /**
     * 流式生成，按增量回调。实现必须保证回调在同一线程按序发生。
     */
    void stream(List<ModelMessage> messages, Consumer<String> onDelta);
}
