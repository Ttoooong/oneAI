package com.oneai.account;

/**
 * OAuth 提供方抽象。新增提供方只需实现该接口并注册为 Spring Bean。
 */
public interface OAuthProvider {

    String name();

    boolean enabled();

    String authorizeUrl(String state);

    OAuthUser exchange(String code);
}
