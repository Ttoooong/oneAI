package com.oneai.account;

/** 第三方登录返回的用户信息。 */
public record OAuthUser(String subject, String email, String displayName) {
}
