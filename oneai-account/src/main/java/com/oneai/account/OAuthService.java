package com.oneai.account;

import com.oneai.common.error.ApiException;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * OAuth 提供方注册表：按名称选择实现，未启用时给出明确错误。
 */
@Service
public class OAuthService {

    private final List<OAuthProvider> providers;

    public OAuthService(List<OAuthProvider> providers) {
        this.providers = providers;
    }

    public OAuthProvider require(String provider) {
        String name = provider == null ? "" : provider.strip().toLowerCase();
        return providers.stream()
                .filter(item -> item.name().equalsIgnoreCase(name))
                .filter(OAuthProvider::enabled)
                .findFirst()
                .orElseThrow(() -> ApiException.validation("不支持的登录方式或未配置：" + provider));
    }

    public String authorizeUrl(String provider, String state) {
        return require(provider).authorizeUrl(state);
    }

    public OAuthUser exchange(String provider, String code) {
        return require(provider).exchange(code);
    }
}
