package com.oneai.gateway;

import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.ai.UsageAwareChatModel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 网关对话执行：解析路由 → 逐个目标尝试 → 熔断与降级。
 *
 * <p>降级规则：
 * <ul>
 *   <li>未命中路由：回退到部署配置的默认模型，保持旧客户端行为；</li>
 *   <li>熔断打开：跳过该目标，直接尝试下一个；</li>
 *   <li>流式已产生增量后失败：无法安全重试，直接抛 502，避免拼接两段回答；</li>
 *   <li>全部失败：抛 {@link UpstreamUnavailableException}，由控制器输出结构化错误。</li>
 * </ul>
 */
@Service
public class GatewayChatService {

    private static final Logger log = LoggerFactory.getLogger(GatewayChatService.class);

    private final ModelRouter router;
    private final ChatModelFactory chatModelFactory;
    private final CircuitBreakerRegistry circuitBreaker;
    private final ProviderCredentialCipher cipher;
    private final ChatModel defaultChatModel;

    public GatewayChatService(ModelRouter router, ChatModelFactory chatModelFactory,
                              CircuitBreakerRegistry circuitBreaker,
                              ProviderCredentialCipher cipher, ChatModel defaultChatModel) {
        this.router = router;
        this.chatModelFactory = chatModelFactory;
        this.circuitBreaker = circuitBreaker;
        this.cipher = cipher;
        this.defaultChatModel = defaultChatModel;
    }

    /** 部署默认模型名，供 /v1/models 与未配置路由时的响应标识。 */
    public String defaultModelName() {
        return defaultChatModel.name();
    }

    public ChatExecution chat(String tenantId, String requestedModel, List<ModelMessage> messages,
                              Consumer<String> onDelta) {
        return chat(tenantId, requestedModel, messages, ignored -> {
        }, onDelta);
    }

    /**
     * @param onModelResolved 在真正开始输出前回调实际模型名，便于网关写响应头
     */
    public ChatExecution chat(String tenantId, String requestedModel, List<ModelMessage> messages,
                              Consumer<String> onModelResolved, Consumer<String> onDelta) {
        return chat(tenantId, requestedModel, messages, true, onModelResolved, onDelta);
    }

    /**
     * @param streaming        非流式时优先调用支持 usage 的完整接口，拿到上游真实 token 数
     * @param onModelResolved  在真正开始输出前回调实际模型名
     */
    public ChatExecution chat(String tenantId, String requestedModel, List<ModelMessage> messages,
                              boolean streaming, Consumer<String> onModelResolved,
                              Consumer<String> onDelta) {
        List<RouteCandidate> candidates = router.resolve(tenantId, requestedModel);
        int promptTokens = messages.stream()
                .mapToInt(message -> TokenCounter.estimate(message.content())).sum();

        if (candidates.isEmpty()) {
            if (!streaming && defaultChatModel instanceof UsageAwareChatModel aware) {
                UsageAwareChatModel.Completion completion = aware.complete(messages);
                onModelResolved.accept(defaultChatModel.name());
                return new ChatExecution(null, defaultChatModel.name(), null, null,
                        completion.content(), completion.promptTokens(), completion.completionTokens(),
                        completion.estimated());
            }
            StringBuilder content = new StringBuilder();
            onModelResolved.accept(defaultChatModel.name());
            defaultChatModel.stream(messages, delta -> {
                content.append(delta);
                onDelta.accept(delta);
            });
            String text = content.toString();
            return new ChatExecution(null, defaultChatModel.name(), null, null, text,
                    promptTokens, TokenCounter.estimate(text), true);
        }

        List<String> failures = new ArrayList<>();
        for (RouteCandidate candidate : candidates) {
            String breakerKey = candidate.breakerKey();
            if (!circuitBreaker.allow(breakerKey)) {
                failures.add(candidate.label() + "：熔断中");
                continue;
            }
            AtomicBoolean emitted = new AtomicBoolean(false);
            StringBuilder content = new StringBuilder();
            try {
                String apiKey = cipher.decrypt(candidate.provider().getCredentialCipher());
                ChatModel model = chatModelFactory.create(candidate.provider().getProtocol(),
                        candidate.provider().getBaseUrl(), apiKey, candidate.definition().getModelKey());
                if (!streaming && model instanceof UsageAwareChatModel aware) {
                    UsageAwareChatModel.Completion completion = aware.complete(messages);
                    circuitBreaker.recordSuccess(breakerKey);
                    onModelResolved.accept(candidate.definition().getModelKey());
                    return new ChatExecution(candidate.alias(), candidate.definition().getModelKey(),
                            candidate.provider().getId(), candidate.definition().getId(),
                            completion.content(), completion.promptTokens(),
                            completion.completionTokens(), completion.estimated());
                }
                onModelResolved.accept(candidate.definition().getModelKey());
                model.stream(messages, delta -> {
                    emitted.set(true);
                    content.append(delta);
                    onDelta.accept(delta);
                });
                circuitBreaker.recordSuccess(breakerKey);
                String text = content.toString();
                return new ChatExecution(candidate.alias(), candidate.definition().getModelKey(),
                        candidate.provider().getId(), candidate.definition().getId(), text,
                        promptTokens, TokenCounter.estimate(text), true);
            } catch (GatewayClientClosedException ex) {
                // 客户端主动断开，不代表上游故障：记中性结果释放半开探测，
                // 否则该目标会永久卡在半开状态而不可用。
                circuitBreaker.recordNeutral(breakerKey);
                throw ex;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure(breakerKey);
                if (emitted.get()) {
                    throw new UpstreamUnavailableException(
                            "模型 " + candidate.label() + " 流式输出中断", ex);
                }
                log.warn("路由目标失败，尝试降级：{} - {}", candidate.label(), ex.getMessage());
                failures.add(candidate.label() + "：" + ex.getMessage());
            }
        }
        throw new UpstreamUnavailableException("所有模型路由目标均不可用：" + String.join("；", failures));
    }
}
