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
            @Size(max = 64) String inviteToken) {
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

    public record MemberView(
            String id,
            String userId,
            String email,
            String displayName,
            String role,
            java.time.Instant createdAt) {
    }

    public record InviteMemberRequest(
            @NotBlank @Email String email,
            @Size(max = 16) String role) {
    }

    public record UpdateMemberRoleRequest(@NotBlank @Size(max = 16) String role) {
    }

    /** 用户可见的工作空间及自己的角色。 */
    public record WorkspaceView(String tenantId, String name, String slug, String role) {
    }

    public record InviteLinkView(
            String id,
            String email,
            String role,
            String token,
            String invitePath,
            java.time.Instant expiresAt,
            java.time.Instant usedAt,
            java.time.Instant createdAt) {
    }

    public record CreateInviteRequest(
            @Size(max = 16) String role,
            @Email @Size(max = 128) String email,
            Integer expiresInDays) {
    }

    /** 邀请链接的公开预览：不暴露租户 ID 与邀请人信息。 */
    public record InvitePreviewView(
            String tenantName,
            String email,
            String role,
            boolean valid,
            String reason,
            java.time.Instant expiresAt) {
    }

    public record EmailTokenRequest(@NotBlank @Email String email) {
    }

    public record VerifyEmailRequest(@NotBlank String token) {
    }

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record MessageView(String message) {
    }

    public record OAuthAuthorizeView(String provider, String url, boolean enabled) {
    }

    public record OAuthCallbackRequest(@NotBlank String code) {
    }

    private AuthDtos() {
    }
}
