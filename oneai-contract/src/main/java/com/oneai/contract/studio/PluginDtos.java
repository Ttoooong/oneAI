package com.oneai.contract.studio;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 插件契约：HTTP 插件与 OpenAPI 导入。
 */
public final class PluginDtos {

    public record PluginView(
            String id,
            String name,
            String description,
            String type,
            String method,
            String url,
            Map<String, String> headers,
            String schema,
            boolean enabled,
            Instant createdAt,
            Instant updatedAt) {
    }

    public record CreatePluginRequest(
            @NotBlank @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 16) String type,
            @NotBlank @Size(max = 16) String method,
            @NotBlank @Size(max = 1024) String url,
            Map<String, String> headers,
            String schema,
            Boolean enabled) {
    }

    public record UpdatePluginRequest(
            @Size(max = 128) String name,
            @Size(max = 512) String description,
            @Size(max = 16) String method,
            @Size(max = 1024) String url,
            Map<String, String> headers,
            Boolean enabled) {
    }

    public record InvokePluginRequest(Map<String, Object> arguments) {
    }

    public record InvokePluginResult(String content, int status, long durationMs) {
    }

    public record ImportOpenApiRequest(@NotBlank String spec) {
    }

    public record ImportOpenApiResult(int imported, List<PluginView> plugins) {
    }

    private PluginDtos() {
    }
}
