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
            @NotBlank @Size(max = 64) String tenantName) {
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

    private AuthDtos() {
    }
}
