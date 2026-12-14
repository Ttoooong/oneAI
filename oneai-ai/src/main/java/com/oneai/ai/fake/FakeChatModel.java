package com.oneai.ai.fake;

import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import java.util.List;
import java.util.function.Consumer;

/**
 * 本地模拟对话模型：不访问外网，输出可预测，供开发与测试使用。
 *
 * <p>回答内容由最后一条用户消息推导，按固定长度切片回调，便于断言流式行为。
 */
public class FakeChatModel implements ChatModel {

    private final int chunkSize;

    public FakeChatModel(int chunkSize) {
        this.chunkSize = Math.max(1, chunkSize);
    }

    @Override
    public String name() {
        return "fake-chat";
    }

    @Override
    public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
        String question = messages.stream()
                .filter(m -> "user".equals(m.role()))
                .reduce((first, second) -> second)
                .map(ModelMessage::content)
                .orElse("");
        String answer = "这是 oneAI 的模拟回答。你的问题是：" + question;
        for (int i = 0; i < answer.length(); i += chunkSize) {
            onDelta.accept(answer.substring(i, Math.min(answer.length(), i + chunkSize)));
        }
    }
}
