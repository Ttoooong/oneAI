package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.CreatePluginRequest;
import com.oneai.contract.studio.StudioDtos.ImportOpenApiResponse;
import com.oneai.contract.studio.StudioDtos.InvokePluginResponse;
import com.oneai.contract.studio.StudioDtos.PluginParam;
import com.oneai.contract.studio.StudioDtos.PluginView;
import com.oneai.contract.studio.StudioDtos.UpdatePluginRequest;
import com.oneai.dal.entity.PluginEntity;
import com.oneai.dal.repo.PluginRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 插件市场：把 HTTP 接口包装成可复用的工具。
 *
 * <p>支持直接创建、导入 OpenAPI（YAML/JSON）文档；调用时按参数渲染 URL、请求头与请求体，
 * 因此同一个插件可以被工作流节点和 Agent 共享。
 */
@Service
public class PluginService {

    private static final int MAX_RESPONSE = 4000;
    private static final int TIMEOUT_SECONDS = 30;
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.\\-]+)\\s*}}");
    private static final List<String> HTTP_METHODS =
            List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private final PluginRepository pluginRepository;
    private final ObjectMapper objectMapper;
    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory());
    private final HttpClient httpClient;

    public PluginService(PluginRepository pluginRepository, ObjectMapper objectMapper) {
        this.pluginRepository = pluginRepository;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Transactional(readOnly = true)
    public List<PluginView> list(String tenantId) {
        return pluginRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(PluginService::toView)
                .toList();
    }

    @Transactional
    public PluginView create(String tenantId, CreatePluginRequest request) {
        PluginEntity entity = new PluginEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setDescription(request.description());
        entity.setMethod(normalizeMethod(request.method()));
        entity.setUrl(request.url().strip());
        entity.setHeaders(writeJson(request.headers() == null ? Map.of() : request.headers()));
        entity.setBodyTemplate(request.bodyTemplate());
        entity.setParams(writeJson(request.params() == null ? List.of() : request.params()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        pluginRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public PluginView update(String tenantId, String pluginId, UpdatePluginRequest request) {
        PluginEntity entity = require(tenantId, pluginId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().strip());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.method() != null && !request.method().isBlank()) {
            entity.setMethod(normalizeMethod(request.method()));
        }
        if (request.url() != null && !request.url().isBlank()) {
            entity.setUrl(request.url().strip());
        }
        if (request.headers() != null) {
            entity.setHeaders(writeJson(request.headers()));
        }
        if (request.bodyTemplate() != null) {
            entity.setBodyTemplate(request.bodyTemplate());
        }
        if (request.params() != null) {
            entity.setParams(writeJson(request.params()));
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        entity.setUpdatedAt(Instant.now());
        pluginRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String pluginId) {
        pluginRepository.delete(require(tenantId, pluginId));
    }

    @Transactional(readOnly = true)
    public PluginEntity require(String tenantId, String pluginId) {
        PluginEntity entity = pluginRepository.findByIdAndTenantId(pluginId, tenantId);
        if (entity == null) {
            throw ApiException.notFound("插件不存在");
        }
        return entity;
    }

    @Transactional(readOnly = true)
    public List<PluginEntity> find(String tenantId, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return pluginRepository.findByTenantIdAndIdIn(tenantId, ids);
    }

    @Transactional(readOnly = true)
    public InvokePluginResponse invoke(String tenantId, String pluginId, Map<String, Object> arguments) {
        PluginEntity plugin = require(tenantId, pluginId);
        if (!plugin.isEnabled()) {
            throw ApiException.validation("插件已停用：" + plugin.getName());
        }
        return invoke(plugin, arguments == null ? Map.of() : arguments);
    }

    /** 供工作流节点与 Agent 直接调用，避免重复查询。 */
    public InvokePluginResponse invoke(PluginEntity plugin, Map<String, Object> arguments) {
        String url = render(plugin.getUrl(), arguments);
        if (url.isBlank()) {
            throw ApiException.validation("插件 URL 为空");
        }
        String body = render(plugin.getBodyTemplate(), arguments);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(TIMEOUT_SECONDS));
            Map<String, String> headers = readHeaders(plugin.getHeaders());
            boolean hasContentType = false;
            for (Map.Entry<String, String> header : headers.entrySet()) {
                builder.header(header.getKey(), render(header.getValue(), arguments));
                hasContentType |= "content-type".equalsIgnoreCase(header.getKey());
            }
            if ("GET".equals(plugin.getMethod()) || body.isBlank()) {
                builder.method(plugin.getMethod(), HttpRequest.BodyPublishers.noBody());
            } else {
                if (!hasContentType) {
                    builder.header("Content-Type", "application/json");
                }
                builder.method(plugin.getMethod(),
                        HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            }
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new InvokePluginResponse(truncate(response.body(), MAX_RESPONSE), response.statusCode());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("插件调用被中断");
        } catch (Exception ex) {
            throw ApiException.upstream("插件调用失败：" + ex.getMessage());
        }
    }

    /** 导入 OpenAPI 3 / Swagger 2：每个 operation 生成一个 HTTP 插件。 */
    @Transactional
    public ImportOpenApiResponse importOpenApi(String tenantId, String spec) {
        Map<String, Object> root = parseSpec(spec);
        Object pathsRaw = root.get("paths");
        if (!(pathsRaw instanceof Map<?, ?> paths) || paths.isEmpty()) {
            throw ApiException.validation("OpenAPI 文档缺少 paths 定义");
        }
        String baseUrl = resolveBaseUrl(root);
        List<PluginView> created = new ArrayList<>();
        for (Map.Entry<?, ?> pathEntry : paths.entrySet()) {
            String path = String.valueOf(pathEntry.getKey());
            if (!(pathEntry.getValue() instanceof Map<?, ?> operations)) {
                continue;
            }
            for (String method : List.of("get", "post", "put", "patch", "delete")) {
                Object operation = operations.get(method);
                if (!(operation instanceof Map<?, ?> operationMap)) {
                    continue;
                }
                String name = text(operationMap.get("operationId"));
                if (name.isBlank()) {
                    name = method.toUpperCase() + " " + path;
                }
                String description = text(operationMap.get("summary"));
                if (description.isBlank()) {
                    description = text(operationMap.get("description"));
                }
                List<PluginParam> params = readOpenApiParams(operationMap);
                created.add(create(tenantId, new CreatePluginRequest(
                        truncate(name, 120), truncate(description, 500), method.toUpperCase(),
                        baseUrl + path, Map.of(), "", params, true)));
            }
        }
        if (created.isEmpty()) {
            throw ApiException.validation("OpenAPI 文档中没有可导入的接口");
        }
        return new ImportOpenApiResponse(created.size(), created);
    }

    private Map<String, Object> parseSpec(String spec) {
        try {
            String trimmed = spec.stripLeading();
            Map<String, Object> parsed = trimmed.startsWith("{")
                    ? objectMapper.readValue(trimmed, new TypeReference<Map<String, Object>>() {
                    })
                    : yamlMapper.readValue(trimmed, new TypeReference<Map<String, Object>>() {
                    });
            if (parsed.get("openapi") == null && parsed.get("swagger") == null) {
                throw ApiException.validation("不是有效的 OpenAPI / Swagger 文档");
            }
            return parsed;
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.validation("OpenAPI 文档解析失败：" + ex.getMessage());
        }
    }

    private static String resolveBaseUrl(Map<String, Object> root) {
        Object servers = root.get("servers");
        if (servers instanceof List<?> list && !list.isEmpty() && list.get(0) instanceof Map<?, ?> server) {
            return text(server.get("url"));
        }
        String host = text(root.get("host"));
        if (!host.isBlank()) {
            String scheme = "https";
            Object schemes = root.get("schemes");
            if (schemes instanceof List<?> list && !list.isEmpty()) {
                scheme = text(list.get(0));
            }
            return scheme + "://" + host + text(root.get("basePath"));
        }
        return "";
    }

    private static List<PluginParam> readOpenApiParams(Map<?, ?> operation) {
        List<PluginParam> params = new ArrayList<>();
        Object raw = operation.get("parameters");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> param)) {
                    continue;
                }
                String name = text(param.get("name"));
                if (name.isBlank() || "header".equals(text(param.get("in")))) {
                    continue;
                }
                String type = "string";
                if (param.get("schema") instanceof Map<?, ?> schema) {
                    type = text(schema.get("type")).isBlank() ? "string" : text(schema.get("type"));
                } else if (!text(param.get("type")).isBlank()) {
                    type = text(param.get("type"));
                }
                params.add(new PluginParam(name, type, text(param.get("description")),
                        Boolean.parseBoolean(text(param.get("required")))));
            }
        }
        return params;
    }

    private static String render(String template, Map<String, Object> arguments) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            Object value = arguments.get(matcher.group(1));
            matcher.appendReplacement(result, Matcher.quoteReplacement(value == null ? "" : String.valueOf(value)));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String normalizeMethod(String method) {
        String value = method == null || method.isBlank() ? "GET" : method.strip().toUpperCase();
        if (!HTTP_METHODS.contains(value)) {
            throw ApiException.validation("不支持的请求方法：" + method);
        }
        return value;
    }

    private Map<String, String> readHeaders(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, String>>() {
            });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private List<PluginParam> readParams(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<PluginParam>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            throw ApiException.validation("插件配置无法序列化：" + ex.getMessage());
        }
    }

    private static PluginView toView(PluginEntity entity) {
        return new PluginView(entity.getId(), entity.getName(), entity.getDescription(), entity.getMethod(),
                entity.getUrl(), readHeadersStatic(entity.getHeaders()), entity.getBodyTemplate(),
                readParamsStatic(entity.getParams()), entity.isEnabled(), entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private static Map<String, String> readHeadersStatic(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return new ObjectMapper().readValue(json, new TypeReference<LinkedHashMap<String, String>>() {
            });
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private static List<PluginParam> readParamsStatic(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return new ObjectMapper().readValue(json, new TypeReference<List<PluginParam>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
