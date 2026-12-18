package com.oneai.modelgateway;

import com.oneai.ai.ProviderChatModelFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 网关装配：把 AI 模块的工厂适配为网关端口，便于测试替换。
 */
@Configuration
public class GatewayConfig {

    @Bean
    public ChatModelFactory chatModelFactory(ProviderChatModelFactory providerChatModelFactory) {
        return providerChatModelFactory::create;
    }
}
