package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.agent.ToolSpec;
import com.oneai.contract.studio.StudioDtos.McpToolView;
import com.oneai.contract.studio.StudioDtos.SkillParam;
import com.oneai.dal.entity.McpServerEntity;
import com.oneai.dal.entity.SkillEntity;
import com.oneai.dal.repo.McpServerRepository;
import com.oneai.dal.repo.SkillRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * 统一工具注册表：把 MCP 工具、技能转换成模型可调用的 {@link ToolSpec}。
 *
 * <p>这里是"能力可组合"的落点：Agent 与工作流都从同一个注册表取工具，
 * 新增一种工具来源只需要在这里加一个适配，不需要改编排逻辑。
 *
 * <p>工具名做了归一化与去重：不同 MCP 服务器可能有同名工具，而模型侧的工具名必须唯一，
 * 冲突时追加序号，但调用时仍然路由到正确的服务器。
 */
@Service
public class ToolRegistry {

    private static final int MAX_TOOLS = 32;
    private static final int MAX_NAME_LENGTH = 48;
    private static final String EMPTY_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";

    private final McpServerRepository mcpServerRepository;
    private final McpService mcpService;
    private final SkillRepository skillRepository;
    private final SkillService skillService;
    private final ObjectMapper objectMapper;

    public ToolRegistry(McpServerRepository mcpServerRepository, McpService mcpService,
                        SkillRepository skillRepository, SkillService skillService,
                        ObjectMapper objectMapper) {
        this.mcpServerRepository = mcpServerRepository;
        this.mcpService = mcpService;
        this.skillRepository = skillRepository;
        this.skillService = skillService;
        this.objectMapper = objectMapper;
    }

    public List<ToolSpec> forApp(String tenantId, String userId, List<String> serverIds, List<String> skillIds) {
        List<ToolSpec> tools = new ArrayList<>();
        Set<String> usedNames = new LinkedHashSet<>();
        addMcpTools(tenantId, serverIds, tools, usedNames);
        addSkills(tenantId, userId, skillIds, tools, usedNames);
        return tools.size() <= MAX_TOOLS ? tools : new ArrayList<>(tools.subList(0, MAX_TOOLS));
    }

    private void addMcpTools(String tenantId, List<String> serverIds, List<ToolSpec> tools,
                             Set<String> usedNames) {
        if (serverIds == null || serverIds.isEmpty()) {
            return;
        }
        for (McpServerEntity server : mcpServerRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            if (!server.isEnabled() || !serverIds.contains(server.getId())) {
                continue;
            }
            for (McpToolView tool : readTools(server.getTools())) {
                String exposedName = uniqueName(usedNames, tool.name(),
                        "tool_" + Integer.toHexString(String.valueOf(tool.name()).hashCode()));
                String schema = writeSchema(tool.inputSchema());
                String serverId = server.getId();
                String toolName = tool.name();
                tools.add(new ToolSpec(exposedName, tool.description(), schema, "MCP",
                        arguments -> mcpService.callTool(tenantId, serverId, toolName, arguments).content()));
            }
        }
    }

    private void addSkills(String tenantId, String userId, List<String> skillIds, List<ToolSpec> tools,
                           Set<String> usedNames) {
        if (skillIds == null || skillIds.isEmpty()) {
            return;
        }
        for (SkillEntity skill : skillRepository.findByTenantIdAndIdIn(tenantId, skillIds)) {
            if (!skill.isEnabled()) {
                continue;
            }
            String skillId = skill.getId();
            String idPart = skillId == null ? "unknown" : skillId.substring(0, Math.min(8, skillId.length()));
            String exposedName = uniqueName(usedNames, skill.getName(), "skill_" + idPart);
            String schema = skillSchema(readParams(skill.getParams()));
            tools.add(new ToolSpec(exposedName, skill.getDescription(), schema, "SKILL",
                    arguments -> skillService.run(tenantId, userId, skillId, toSkillInput(arguments)).output()));
        }
    }

    /** 技能只接收一段文本输入，多参数时序列化成 JSON，避免丢失信息。 */
    private String toSkillInput(Map<String, Object> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return "";
        }
        if (arguments.size() == 1) {
            Object value = arguments.values().iterator().next();
            return value == null ? "" : String.valueOf(value);
        }
        try {
            return objectMapper.writeValueAsString(arguments);
        } catch (Exception ex) {
            return String.valueOf(arguments);
        }
    }

    private String skillSchema(List<SkillParam> params) {
        if (params.isEmpty()) {
            return EMPTY_SCHEMA;
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (SkillParam param : params) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("type", param.type() == null || param.type().isBlank() ? "string" : param.type());
            if (param.description() != null && !param.description().isBlank()) {
                field.put("description", param.description());
            }
            properties.put(param.name(), field);
            if (param.required()) {
                required.add(param.name());
            }
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        return writeSchema(schema);
    }

    private String writeSchema(Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return EMPTY_SCHEMA;
        }
        try {
            return objectMapper.writeValueAsString(schema);
        } catch (Exception ex) {
            return EMPTY_SCHEMA;
        }
    }

    private String uniqueName(Set<String> used, String raw, String fallback) {
        String sanitized = sanitize(raw);
        String base = sanitized == null ? sanitize(fallback) : sanitized;
        if (base == null) {
            base = "tool";
        }
        String candidate = base;
        int index = 1;
        while (used.contains(candidate)) {
            index++;
            String suffix = "_" + index;
            candidate = base.length() + suffix.length() > MAX_NAME_LENGTH
                    ? base.substring(0, MAX_NAME_LENGTH - suffix.length()) + suffix
                    : base + suffix;
        }
        used.add(candidate);
        return candidate;
    }

    /** 中文名会被替换成下划线，清洗后没有有效字符时返回 null，由调用方给稳定兜底名。 */
    private static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim()
                .replaceAll("[^A-Za-z0-9_-]", "_")
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "");
        if (value.isBlank()) {
            return null;
        }
        return value.length() <= MAX_NAME_LENGTH ? value : value.substring(0, MAX_NAME_LENGTH);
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

    private List<SkillParam> readParams(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<SkillParam>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}
