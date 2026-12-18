package com.oneai.modelgateway;

import com.oneai.common.security.CredentialCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 模型供应商凭据加解密，复用通用 AES-GCM 实现并注入主密钥。
 */
@Component
public class ProviderCredentialCipher extends CredentialCipher {

    public ProviderCredentialCipher(
            @Value("${oneai.security.master-key:oneai-local-master-key-change-in-production}")
            String masterKey) {
        super(masterKey);
    }
}
