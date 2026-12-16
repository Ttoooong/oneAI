package com.oneai.ai.springai;

import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.ai.UsageAwareChatModel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * Spring AI 对话适配器。
 *
 * <p>把 oneAI 的 {@link ChatModel} 端口映射到 Spring AI 的 ChatModel，业务模块不感知 Spring AI 类型。
 * 流式语义保持一致：每次回调一个增量片段，且在同一线程按序发生。
 */
public class SpringAiChatModel implements ChatModel, UsageAwareChatModel {

    private final org.springframework.ai.chat.model.ChatModel delegate;
    private final String modelName;

    public SpringAiChatModel(org.springframework.ai.chat.model.ChatModel delegate, String modelName) {
        this.delegate = delegate;
        this.modelName = modelName;
    }

    @Override
    public String name() {
        return modelName;
    }

    @Override
    public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
        delegate.stream(new Prompt(toSpringMessages(messages)))
                .doOnNext(response -> {
                    if (response == null || response.getResult() == null
                            || response.getResult().getOutput() == null) {
                        return;
                    }
                    String text = response.getResult().getOutput().getText();
                    if (text != null && !text.isEmpty()) {
                        onDelta.accept(text);
                    }
                })
                .blockLast();
    }

    /** 非流式调用：优先采用上游返回的 usage，缺失时本地估算并标记。 */
    @Override
    public Completion complete(List<ModelMessage> messages) {
        ChatResponse response = delegate.call(new Prompt(toSpringMessages(messages)));
        String content = response == null || response.getResult() == null
                || response.getResult().getOutput() == null
                ? "" : response.getResult().getOutput().getText();
        if (content == null) {
            content = "";
        }
        int promptTokens = 0;
        int completionTokens = 0;
        boolean estimated = true;
        Usage usage = response == null || response.getMetadata() == null
                ? null : response.getMetadata().getUsage();
        if (usage != null && usage.getPromptTokens() != null
                && usage.getCompletionTokens() != null
                && (usage.getPromptTokens() > 0 || usage.getCompletionTokens() > 0)) {
            promptTokens = usage.getPromptTokens();
            completionTokens = usage.getCompletionTokens();
            estimated = false;
        }
        if (estimated) {
            int promptEstimate = messages.stream()
                    .mapToInt(message -> TokenCounter.estimate(message.content())).sum();
            promptTokens = promptEstimate;
            completionTokens = TokenCounter.estimate(content);
        }
        return new Completion(content, promptTokens, completionTokens, estimated);
    }

    /** 角色映射：system / assistant / 其余按 user 处理，未知角色不丢消息。 */
    public static List<Message> toSpringMessages(List<ModelMessage> messages) {
        List<Message> result = new ArrayList<>(messages.size());
        for (ModelMessage message : messages) {
            String content = message.content() == null ? "" : message.content();
            String role = message.role() == null ? "user" : message.role().toLowerCase();
            switch (role) {
                case "system" -> result.add(new SystemMessage(content));
                case "assistant" -> result.add(new AssistantMessage(content));
                default -> result.add(new UserMessage(content));
            }
        }
        return result;
    }
}
