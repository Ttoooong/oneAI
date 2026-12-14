package com.oneai.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.AppView;
import com.oneai.contract.studio.StudioDtos.CreateAppRequest;
import com.oneai.contract.studio.StudioDtos.UpdateAppRequest;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.repo.AppRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用服务：对话应用、工作流应用、Agent 应用的统一管理。
 *
 * <p>三种类型共享同一张表与同一套 CRUD，差异只在 {@code config} 的 JSON 结构，
 * 新建时按类型写入可直接运行的默认配置，避免出现"建出来不能用"的空应用。
 */
@Service
public class AppService {

    private static final String DEFAULT_SYSTEM_PROMPT = """
            你是 oneAI 的智能助手。
            回答要求：优先依据提供的资料，资料不足时明确说明缺少什么，不要编造；语言与用户保持一致。
            """;

    private final AppRepository appRepository;
    private final ObjectMapper objectMapper;

    public AppService(AppRepository appRepository, ObjectMapper objectMapper) {
        this.appRepository = appRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AppView create(String tenantId, CreateAppRequest request) {
        String type = normalizeType(request.type());
        AppEntity entity = new AppEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setType(type);
        entity.setDescription(request.description());
        entity.setIcon(request.icon() == null || request.icon().isBlank() ? defaultIcon(type) : request.icon());
        entity.setConfig(writeJson(request.config() == null || request.config().isEmpty()
                ? defaultConfig(type, request.name().strip())
                : request.config()));
        entity.setPublished(false);
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        appRepository.save(entity);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<AppView> list(String tenantId, String type) {
        List<AppEntity> entities = (type == null || type.isBlank())
                ? appRepository.findByTenantIdOrderByUpdatedAtDesc(tenantId)
                : appRepository.findByTenantIdAndTypeOrderByUpdatedAtDesc(tenantId, normalizeType(type));
        return entities.stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public AppView get(String tenantId, String appId) {
        return toView(require(tenantId, appId));
    }

    @Transactional
    public AppView update(String tenantId, String appId, UpdateAppRequest request) {
        AppEntity entity = require(tenantId, appId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().strip());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.icon() != null && !request.icon().isBlank()) {
            entity.setIcon(request.icon());
        }
        if (request.published() != null) {
            entity.setPublished(request.published());
        }
        if (request.config() != null) {
            entity.setConfig(writeJson(request.config()));
        }
        entity.setUpdatedAt(Instant.now());
        appRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String appId) {
        appRepository.delete(require(tenantId, appId));
    }

    @Transactional(readOnly = true)
    public AppEntity require(String tenantId, String appId) {
        return appRepository.findByIdAndTenantId(appId, tenantId)
                .orElseThrow(() -> ApiException.notFound("应用不存在"));
    }

    public AppView toView(AppEntity entity) {
        return new AppView(entity.getId(), entity.getName(), entity.getType(), entity.getDescription(),
                entity.getIcon(), entity.isPublished(), readJson(entity.getConfig()),
                entity.getCreatedAt(), entity.getUpdatedAt());
    }

    public Map<String, Object> readJson(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, objectMapper.getTypeFactory()
                    .constructMapType(LinkedHashMap.class, String.class, Object.class));
        } catch (JsonProcessingException ex) {
            throw ApiException.upstream("应用配置解析失败：" + ex.getOriginalMessage());
        }
    }

    public String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw ApiException.validation("配置无法序列化：" + ex.getOriginalMessage());
        }
    }

    private static String normalizeType(String type) {
        if (type == null) {
            throw ApiException.validation("应用类型不能为空");
        }
        String value = type.strip().toUpperCase();
        if (!value.equals("CHAT") && !value.equals("WORKFLOW") && !value.equals("AGENT")) {
            throw ApiException.validation("不支持的应用类型：" + type);
        }
        return value;
    }

    private static String defaultIcon(String type) {
        return switch (type) {
            case "WORKFLOW" -> "flow";
            case "AGENT" -> "agent";
            default -> "chat";
        };
    }

    /** 新建即带一份能直接运行的默认配置。 */
    private static Map<String, Object> defaultConfig(String type, String name) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("model", "oneai-default");
        config.put("systemPrompt", DEFAULT_SYSTEM_PROMPT);
        config.put("knowledgeBaseIds", List.of());
        if ("CHAT".equals(type)) {
            config.put("openingMessage", "你好，我是 " + name + "，有什么可以帮你？");
        } else if ("AGENT".equals(type)) {
            config.put("skillIds", List.of());
            config.put("mcpServerIds", List.of());
            config.put("maxSteps", 6);
        } else {
            Map<String, Object> start = new LinkedHashMap<>();
            start.put("id", "start");
            start.put("type", "START");
            start.put("name", "开始");
            start.put("x", 80);
            start.put("y", 160);
            start.put("config", Map.of("description", "接收用户输入"));

            Map<String, Object> llm = new LinkedHashMap<>();
            llm.put("id", "llm-1");
            llm.put("type", "LLM");
            llm.put("name", "AI 回答");
            llm.put("x", 360);
            llm.put("y", 160);
            llm.put("config", Map.of(
                    "systemPrompt", DEFAULT_SYSTEM_PROMPT,
                    "prompt", "{{input}}"));

            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("id", "answer-1");
            answer.put("type", "ANSWER");
            answer.put("name", "输出");
            answer.put("x", 640);
            answer.put("y", 160);
            answer.put("config", Map.of("template", "{{llm-1.text}}"));

            config.put("graph", Map.of(
                    "nodes", List.of(start, llm, answer),
                    "edges", List.of(
                            Map.of("id", "e1", "source", "start", "target", "llm-1"),
                            Map.of("id", "e2", "source", "llm-1", "target", "answer-1"))));
        }
        return config;
    }
}
