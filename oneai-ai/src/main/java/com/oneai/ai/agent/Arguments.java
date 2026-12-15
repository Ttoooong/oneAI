package com.oneai.ai.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

/** 工具参数解析：非 JSON 直接失败，由调用方转成可回填给模型的错误文本。 */
final class Arguments {

    private Arguments() {
    }

    static Map<String, Object> parse(ObjectMapper objectMapper, String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception ex) {
            throw new IllegalArgumentException("工具参数不是合法 JSON：" + ex.getMessage());
        }
    }
}
