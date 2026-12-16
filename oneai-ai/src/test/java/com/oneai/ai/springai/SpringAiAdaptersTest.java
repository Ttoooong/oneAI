package com.oneai.ai.springai;

import static org.assertj.core.api.Assertions.assertThat;

import com.oneai.ai.ModelMessage;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import reactor.core.publisher.Flux;

/** 适配层单测：不联网，用桩实现验证映射语义。 */
class SpringAiAdaptersTest {

    @Test
    void 流式增量按顺序回调() {
        SpringAiChatModel model = new SpringAiChatModel(new StubChatModel(List.of("你", "好", "！")), "stub");
        StringBuilder output = new StringBuilder();

        model.stream(List.of(ModelMessage.user("hi")), output::append);

        assertThat(output.toString()).isEqualTo("你好！");
        assertThat(model.name()).isEqualTo("stub");
    }

    @Test
    void 角色映射覆盖_system_user_assistant() {
        List<Message> messages = SpringAiChatModel.toSpringMessages(List.of(
                ModelMessage.system("规则"),
                ModelMessage.user("问题"),
                ModelMessage.assistant("回答"),
                new ModelMessage("tool", "未知角色按 user 处理")));

        assertThat(messages).hasSize(4);
        assertThat(messages.get(0)).isInstanceOf(SystemMessage.class);
        assertThat(messages.get(1)).isInstanceOf(UserMessage.class);
        assertThat(messages.get(2)).isInstanceOf(AssistantMessage.class);
        assertThat(messages.get(3)).isInstanceOf(UserMessage.class);
    }

    @Test
    void 向量适配保持顺序与维度() {
        SpringAiEmbeddingModel model =
                new SpringAiEmbeddingModel(new StubEmbeddingModel(), "stub-embedding", 2);

        List<float[]> vectors = model.embed(List.of("a", "bbb"));

        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)[0]).isEqualTo(1f);
        assertThat(vectors.get(1)[0]).isEqualTo(3f);
        assertThat(model.embedQuery("dd")[0]).isEqualTo(2f);
        assertThat(model.dimension()).isEqualTo(2);
        assertThat(model.name()).isEqualTo("stub-embedding");
        assertThat(model.embed(List.of())).isEmpty();
    }

    private static final class StubChatModel implements org.springframework.ai.chat.model.ChatModel {

        private final List<String> chunks;

        private StubChatModel(List<String> chunks) {
            this.chunks = chunks;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(String.join("", chunks)))));
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.fromIterable(chunks)
                    .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
        }
    }

    private static final class StubEmbeddingModel implements org.springframework.ai.embedding.EmbeddingModel {

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            throw new UnsupportedOperationException("测试桩不实现批量调用");
        }

        @Override
        public float[] embed(Document document) {
            return new float[]{document.getText().length(), 1f};
        }

        @Override
        public float[] embed(String text) {
            return new float[]{text.length(), 1f};
        }

        @Override
        public List<float[]> embed(List<String> texts) {
            return texts.stream().map(this::embed).toList();
        }

        @Override
        public int dimensions() {
            return 2;
        }
    }
}
