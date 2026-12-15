package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.PluginDtos.CreatePluginRequest;
import com.oneai.contract.studio.PluginDtos.ImportOpenApiResult;
import com.oneai.contract.studio.PluginDtos.InvokePluginResult;
import com.oneai.contract.studio.PluginDtos.PluginView;
import com.oneai.contract.studio.PluginDtos.UpdatePluginRequest;
import com.oneai.dal.entity.PluginEntity;
import com.oneai.dal.repo.PluginRepository;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 插件生态：HTTP 插件 CRUD、OpenAPI 导入与调用。
 *
 * <p>URL/请求头/请求体支持 {@code {name}} 与 {@code {{name}}} 两种占位符，
 * 未在 URL 中消费的参数会自动进入查询串或 JSON 请求体。
 */
@Service
public class PluginService {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{?\\s*([A-Za-z0-9_.\\-]+)\\s*}}?");
    private static final int MAX_RESPONSE_CHARS = 8000;
    private static final int MAX_IMPORT = 30;
    private static final List<String> METHODS =
            List.of("get", "post", "put", "patch", "delete");

    private final PluginRepository pluginRepository;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public PluginService(PluginRepository pluginRepository, ObjectMapper objectMapper) {
        this.pluginRepository = pluginRepository;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Transactional(readOnly = true)
    public List<PluginView> list(String tenantId) {
        return pluginRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(this::toView)
                .toList();
    }

    @Transactional
    public PluginView create(String tenantId, CreatePluginRequest request) {
        PluginEntity entity = new PluginEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setDescription(request.description());
        entity.setType(request.type() == null || request.type().isBlank()
                ? "HTTP" : request.type().strip().toUpperCase(Locale.ROOT));
        entity.setMethod(normalizeMethod(request.method()));
        entity.setUrl(request.url().strip());
        entity.setHeaders(writeHeaders(request.headers()));
        entity.setSchema(request.schema());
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
            entity.setHeaders(writeHeaders(request.headers()));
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

    /** 调用插件：把参数渲染进 URL，剩余参数按方法决定放查询串还是 JSON 请求体。 */
    public InvokePluginResult invoke(String tenantId, String pluginId, Map<String, Object> arguments) {
        PluginEntity plugin = require(tenantId, pluginId);
        if (!plugin.isEnabled()) {
            throw ApiException.validation("插件已停用");
        }
        return invoke(plugin, arguments == null ? Map.of() : arguments);
    }

    public InvokePluginResult invoke(PluginEntity plugin, Map<String, Object> arguments) {
        long begin = System.currentTimeMillis();
        Map<String, Object> remaining = new LinkedHashMap<>(arguments);
        String url = render(plugin.getUrl(), remaining);
        String method = plugin.getMethod().toUpperCase(Locale.ROOT);
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30));
            Map<String, Object> headerArgs = new LinkedHashMap<>(arguments);
            readHeaders(plugin.getHeaders()).forEach((key, value) ->
                    builder.header(key, render(value, headerArgs)));

            if ("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method)) {
                if (!remaining.isEmpty()) {
                    StringBuilder query = new StringBuilder(url.contains("?") ? "&" : "?");
                    boolean first = true;
                    for (Map.Entry<String, Object> entry : remaining.entrySet()) {
                        if (!first) {
                            query.append('&');
                        }
                        first = false;
                        query.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                                .append('=')
                                .append(URLEncoder.encode(String.valueOf(entry.getValue()),
                                        StandardCharsets.UTF_8));
                    }
                    builder.uri(URI.create(url + query));
                }
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                String body = objectMapper.writeValueAsString(remaining);
                builder.header("Content-Type", "application/json");
                builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            }
            HttpResponse<String> response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new InvokePluginResult(truncate(response.body(), MAX_RESPONSE_CHARS),
                    response.statusCode(), System.currentTimeMillis() - begin);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.upstream("插件调用被中断");
        } catch (ApiException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ApiException.upstream("插件调用失败：" + ex.getMessage());
        }
    }

    /** 解析 OpenAPI（JSON 或 YAML），把每个 operation 导入为独立插件。 */
    @Transactional
    public ImportOpenApiResult importOpenApi(String tenantId, String spec) {
        JsonNode root;
        try {
            root = new YAMLMapper().readTree(spec);
        } catch (Exception ignored) {
            try {
                root = objectMapper.readTree(spec);
            } catch (Exception ex) {
                throw ApiException.validation("OpenAPI 文档无法解析：" + ex.getMessage());
            }
        }
        if (root == null || !root.has("paths")) {
            throw ApiException.validation("OpenAPI 文档缺少 paths");
        }
        String baseUrl = "";
        JsonNode servers = root.get("servers");
        if (servers != null && servers.isArray() && !servers.isEmpty()) {
            baseUrl = servers.get(0).path("url").asText("");
        }
        List<PluginEntity> created = new ArrayList<>();
        JsonNode paths = root.get("paths");
        var pathFields = paths.fields();
        while (pathFields.hasNext() && created.size() < MAX_IMPORT) {
            var pathEntry = pathFields.next();
            String path = pathEntry.getKey();
            JsonNode operations = pathEntry.getValue();
            for (String method : METHODS) {
                JsonNode operation = operations.get(method);
                if (operation == null || created.size() >= MAX_IMPORT) {
                    continue;
                }
                String name = operation.path("operationId").asText("");
                if (name.isBlank()) {
                    name = method.toUpperCase(Locale.ROOT) + " " + path;
                }
                String description = operation.path("summary").asText("");
                if (description.isBlank()) {
                    description = operation.path("description").asText("");
                }
                PluginEntity entity = new PluginEntity();
                entity.setId(UUID.randomUUID().toString());
                entity.setTenantId(tenantId);
                entity.setName(truncate(name, 128));
                entity.setDescription(truncate(description, 512));
                entity.setType("OPENAPI");
                entity.setMethod(method.toUpperCase(Locale.ROOT));
                entity.setUrl((baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl)
                        + path);
                entity.setSchema(truncate(operation.toString(), 20000));
                entity.setEnabled(true);
                Instant now = Instant.now();
                entity.setCreatedAt(now);
                entity.setUpdatedAt(now);
                created.add(pluginRepository.save(entity));
            }
        }
        if (created.isEmpty()) {
            throw ApiException.validation("OpenAPI 文档中没有可导入的接口");
        }
        return new ImportOpenApiResult(created.size(), created.stream().map(this::toView).toList());
    }

    public PluginEntity require(String tenantId, String pluginId) {
        return pluginRepository.findById(pluginId)
                .filter(item -> item.getTenantId().equals(tenantId))
                .orElseThrow(() -> ApiException.notFound("插件不存在"));
    }

    /** 按当前租户可用的插件描述，供 Agent 提示词使用。 */
    @Transactional(readOnly = true)
    public String describePlugins(String tenantId, List<String> pluginIds) {
        StringBuilder sb = new StringBuilder();
        for (PluginEntity plugin : pluginRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            if (!pluginIds.contains(plugin.getId()) || !plugin.isEnabled()) {
                continue;
            }
            sb.append("- ").append(plugin.getId()).append("：").append(plugin.getName())
                    .append("（").append(plugin.getMethod()).append(' ').append(plugin.getUrl()).append('）');
            if (plugin.getDescription() != null && !plugin.getDescription().isBlank()) {
                sb.append(' ').append(plugin.getDescription());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String render(String template, Map<String, Object> arguments) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String key = matcher.group(1);
            Object value = arguments.remove(key);
            String replacement = value == null ? "" : URLEncoder.encode(String.valueOf(value),
                    StandardCharsets.UTF_8);
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private String writeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(headers);
        } catch (Exception ex) {
            return null;
        }
    }

    private Map<String, String> readHeaders(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {
            });
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private PluginView toView(PluginEntity entity) {
        return new PluginView(entity.getId(), entity.getName(), entity.getDescription(), entity.getType(),
                entity.getMethod(), entity.getUrl(), readHeaders(entity.getHeaders()), entity.getSchema(),
                entity.isEnabled(), entity.getCreatedAt(), entity.getUpdatedAt());
    }

    private static String normalizeMethod(String method) {
        String value = method == null ? "GET" : method.strip().toUpperCase(Locale.ROOT);
        if (!METHODS.contains(value.toLowerCase(Locale.ROOT))) {
            throw ApiException.validation("不支持的请求方法：" + method);
        }
        return value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
