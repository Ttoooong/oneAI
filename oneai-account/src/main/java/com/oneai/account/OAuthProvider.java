package com.oneai.account;

/**
 * 第三方登录：授权地址与用户信息获取。
 */
public interface OAuthProvider {

    String name();

    String authorizeUrl(String state);

    OAuthUser fetchUser(String code);
}
