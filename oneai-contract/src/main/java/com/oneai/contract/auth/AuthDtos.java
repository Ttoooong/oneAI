package com.oneai.contract.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 认证相关契约。
 */
public final class AuthDtos {

    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @Size(max = 64) String tenantName,
            String inviteToken) {
    }

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password) {
    }

    public record UserView(String id, String email, String displayName, String role) {
    }

    public record TenantView(String id, String name, String slug) {
    }

    public record AuthView(String token, UserView user, TenantView tenant) {
    }

    public record MeView(UserView user, TenantView tenant) {
    }

    public record ForgotPasswordRequest(@NotBlank @Email String email) {
    }

    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record VerifyEmailRequest(@NotBlank String token) {
    }

    public record OAuthUrlView(String url, String state) {
    }

    public record OAuthCallbackRequest(@NotBlank String code, String state) {
    }

    /** 邮件类操作的统一回执：不暴露邮箱是否存在。 */
    public record MessageView(String message) {
    }

    private AuthDtos() {
    }
}
