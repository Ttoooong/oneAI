package com.oneai.modelgateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.fake.FakeChatModel;
import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.ModelProviderEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 降级与熔断：首目标失败切备用、熔断后跳过、全失败抛 502 语义、客户端断连不熔断。
 */
class GatewayChatServiceTest {

    private final ModelRouter router = Mockito.mock(ModelRouter.class);
    private final CircuitBreakerRegistry breaker = new CircuitBreakerRegistry(2, 60, 1);
    private final ProviderCredentialCipher cipher = new ProviderCredentialCipher("test-master-key");

    @Test
    void 首个目标失败后自动降级到备用模型() {
        Mockito.when(router.resolve("t1", "smart")).thenReturn(List.of(
                candidate("p1", "m1"), candidate("p1", "m2")));
        GatewayChatService service = service((protocol, url, key, model) -> model.equals("m1")
                ? failing("上游 500") : emitting("备用回答"));

        List<String> deltas = new ArrayList<>();
        ChatExecution execution = service.chat("t1", "smart", messages(), deltas::add);

        assertThat(execution.model()).isEqualTo("m2");
        assertThat(execution.routed()).isTrue();
        assertThat(execution.content()).isEqualTo("备用回答");
        assertThat(deltas).containsExactly("备用回答");
        // 单次失败不足以打开熔断（阈值 2），但仍计入了失败窗口
        assertThat(breaker.state("p1:m1")).isEqualTo("CLOSED");
        assertThat(breaker.state("p1:m2")).isEqualTo("CLOSED");
    }

    @Test
    void 熔断打开后直接跳过目标() {
        Mockito.when(router.resolve("t1", "smart")).thenReturn(List.of(
                candidate("p1", "m1"), candidate("p1", "m2")));
        AtomicBoolean m1Called = new AtomicBoolean(false);
        GatewayChatService service = service((protocol, url, key, model) -> {
            if (model.equals("m1")) {
                m1Called.set(true);
                return failing("上游 500");
            }
            return emitting("备用回答");
        });

        service.chat("t1", "smart", messages(), delta -> {
        });
        service.chat("t1", "smart", messages(), delta -> {
        });
        assertThat(m1Called).isTrue();
        assertThat(breaker.state("p1:m1")).isEqualTo("OPEN");

        m1Called.set(false);
        ChatExecution third = service.chat("t1", "smart", messages(), delta -> {
        });
        assertThat(m1Called).isFalse();
        assertThat(third.model()).isEqualTo("m2");
    }

    @Test
    void 全部目标失败抛出上游不可用() {
        Mockito.when(router.resolve("t1", "smart")).thenReturn(List.of(candidate("p1", "m1")));
        GatewayChatService service = service((protocol, url, key, model) -> failing("连接超时"));

        assertThatThrownBy(() -> service.chat("t1", "smart", messages(), delta -> {
        }))
                .isInstanceOf(UpstreamUnavailableException.class)
                .hasMessageContaining("m1")
                .hasMessageContaining("连接超时");
    }

    @Test
    void 未命中路由回退默认模型() {
        Mockito.when(router.resolve("t1", "plain")).thenReturn(List.of());
        GatewayChatService service = service((protocol, url, key, model) -> failing("不应调用"));

        ChatExecution execution = service.chat("t1", "plain", messages(), delta -> {
        });

        assertThat(execution.routed()).isFalse();
        assertThat(execution.model()).isEqualTo("fake-chat");
        assertThat(execution.content()).contains("模拟回答");
    }

    @Test
    void 客户端断连直接透传且不计入熔断() {
        Mockito.when(router.resolve("t1", "smart")).thenReturn(List.of(candidate("p1", "m1")));
        GatewayChatService service = service((protocol, url, key, model) -> new ChatModel() {
            @Override
            public String name() {
                return "emitting";
            }

            @Override
            public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
                onDelta.accept("第一段");
                onDelta.accept("第二段");
            }
        });
        Consumer<String> consumer = delta -> {
            throw new GatewayClientClosedException(new java.io.IOException("broken pipe"));
        };

        assertThatThrownBy(() -> service.chat("t1", "smart", messages(), consumer))
                .isInstanceOf(GatewayClientClosedException.class);
        assertThat(breaker.state("p1:m1")).isEqualTo("CLOSED");
    }

    private GatewayChatService service(ChatModelFactory factory) {
        return new GatewayChatService(router, factory, breaker, cipher, new FakeChatModel(64));
    }

    private static List<ModelMessage> messages() {
        return List.of(new ModelMessage("user", "你好"));
    }

    private static RouteCandidate candidate(String providerId, String modelKey) {
        ModelProviderEntity provider = new ModelProviderEntity();
        provider.setId(providerId);
        provider.setName("供应商" + providerId);
        provider.setProtocol("openai");
        provider.setBaseUrl("http://localhost:1/v1");
        provider.setEnabled(true);

        ModelDefinitionEntity definition = new ModelDefinitionEntity();
        definition.setId("d-" + modelKey);
        definition.setProviderId(providerId);
        definition.setModelKey(modelKey);
        definition.setDisplayName(modelKey);
        definition.setEnabled(true);
        return new RouteCandidate("smart", definition, provider);
    }

    private static ChatModel failing(String message) {
        return new ChatModel() {
            @Override
            public String name() {
                return "failing";
            }

            @Override
            public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
                throw new IllegalStateException(message);
            }
        };
    }

    private static ChatModel emitting(String content) {
        return new ChatModel() {
            @Override
            public String name() {
                return "emitting";
            }

            @Override
            public void stream(List<ModelMessage> messages, Consumer<String> onDelta) {
                onDelta.accept(content);
            }
        };
    }
}
