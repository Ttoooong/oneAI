package com.oneai.ai.agent;

import java.util.Map;

/**
 * 可被模型调用的工具描述。
 *
 * <p>{@code inputSchema} 是 JSON Schema 字符串，直接作为工具定义发给模型；
 * {@code source} 用于区分来源（MCP / SKILL / BUILTIN / HTTP），便于审计与配额。
 */
public record ToolSpec(String name, String description, String inputSchema, String source,
                       ToolInvoker invoker) {

    public ToolSpec {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("工具名不能为空");
        }
        description = description == null ? "" : description;
        inputSchema = inputSchema == null || inputSchema.isBlank()
                ? "{\"type\":\"object\",\"properties\":{}}" : inputSchema;
        source = source == null || source.isBlank() ? "BUILTIN" : source;
    }
}
