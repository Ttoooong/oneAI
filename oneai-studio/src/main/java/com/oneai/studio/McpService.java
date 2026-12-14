package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.CallMcpToolResponse;
import com.oneai.contract.studio.StudioDtos.CreateMcpServerRequest;
import com.oneai.contract.studio.StudioDtos.McpServerView;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import com.oneai.dal.entity.McpServerEntity;
import com.oneai.dal.repo.McpServerRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MCP 服务器管理：注册、连接探测、工具发现、工具调用。
 *
 * <p>工具列表缓存在数据库中，{@code refresh} 时重新拉取，避免每次打开页面都打外部服务。
 */
@Service
public class McpService {

    private final McpServerRepository repository;
    private final ObjectMapper objectMapper;

    public McpService(McpServerRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public McpServerView create(String tenantId, CreateMcpServerRequest request) {
        McpServerEntity entity = new McpServerEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setEndpoint(request.endpoint().strip());
        entity.setTransport(request.transport() == null || request.transport().isBlank()
                ? "HTTP" : request.transport().strip().toUpperCase());
        entity.setHeaders(writeJson(request.headers() == null ? Map.of() : request.headers()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setStatus("UNKNOWN");
        entity.setTools("[]");
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        // 注册即尝试发现工具，让新加入的服务器立刻可用。
        discover(entity);
        repository.save(entity);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<McpServerView> list(String tenantId) {
        return repository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream().map(this::toView).toList();
    }

    @Transactional
    public McpServerView refresh(String tenantId, String serverId) {
        McpServerEntity entity = require(tenantId, serverId);
        discover(entity);
        entity.setUpdatedAt(Instant.now());
        repository.save(entity);
        return toView(entity);
    }

    @Transactional
    public McpServerView setEnabled(String tenantId, String serverId, boolean enabled) {
        McpServerEntity entity = require(tenantId, serverId);
        entity.setEnabled(enabled);
        entity.setUpdatedAt(Instant.now());
        repository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String serverId) {
        repository.delete(require(tenantId, serverId));
    }

    /** 直接试调用工具，用于 MCP Hub 的调试面板。 */
    @Transactional(readOnly = true)
    public CallMcpToolResponse callTool(String tenantId, String serverId, String toolName,
                                        Map<String, Object> arguments) {
        McpServerEntity entity = require(tenantId, serverId);
        if (!entity.isEnabled()) {
            throw ApiException.validation("该 MCP 服务器已被停用");
        }
        String content = client(entity).callTool(toolName, arguments);
        return new CallMcpToolResponse(content, content);
    }

    @Transactional(readOnly = true)
    public McpServerEntity require(String tenantId, String serverId) {
        return repository.findByIdAndTenantId(serverId, tenantId)
                .orElseThrow(() -> ApiException.notFound("MCP 服务器不存在"));
    }

    private void discover(McpServerEntity entity) {
        try {
            List<McpToolView> tools = client(entity).listTools();
            entity.setTools(writeJson(tools));
            entity.setStatus("CONNECTED");
            entity.setLastError(null);
        } catch (Exception ex) {
            entity.setStatus("ERROR");
            entity.setLastError(truncate(ex.getMessage()));
        }
    }

    private McpClient client(McpServerEntity entity) {
        return new McpClient(objectMapper, entity.getEndpoint(), readHeaders(entity.getHeaders()));
    }

    private McpServerView toView(McpServerEntity entity) {
        return new McpServerView(entity.getId(), entity.getName(), entity.getEndpoint(),
                entity.getTransport(), entity.isEnabled(), entity.getStatus(), entity.getLastError(),
                readTools(entity.getTools()), readHeaders(entity.getHeaders()), entity.getCreatedAt());
    }

    private Map<String, String> readHeaders(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, String>>() {
            });
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
    }

    private List<McpToolView> readTools(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<McpToolView>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return "连接失败";
        }
        return value.length() <= 900 ? value : value.substring(0, 900) + "...";
    }
}
