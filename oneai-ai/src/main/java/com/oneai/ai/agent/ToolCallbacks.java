package com.oneai.ai.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * 把 {@link ToolSpec} 转成 Spring AI 的 ToolCallback，只用于向模型声明工具定义。
 *
 * <p>ReAct 循环关闭了 Spring AI 的内部工具执行（{@code internalToolExecutionEnabled=false}），
 * 由 {@link ReActEngine} 自己执行工具，以便记录轨迹、做预算与超时控制。
 */
public final class ToolCallbacks {

    private ToolCallbacks() {
    }

    public static List<ToolCallback> from(List<ToolSpec> specs, ObjectMapper objectMapper) {
        if (specs == null || specs.isEmpty()) {
            return List.of();
        }
        return specs.stream().map(spec -> of(spec, objectMapper)).toList();
    }

    private static ToolCallback of(ToolSpec spec, ObjectMapper objectMapper) {
        ToolDefinition definition = DefaultToolDefinition.builder()
                .name(spec.name())
                .description(spec.description())
                .inputSchema(spec.inputSchema())
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String arguments) {
                try {
                    return spec.invoker().invoke(Arguments.parse(objectMapper, arguments));
                } catch (Exception ex) {
                    return "工具执行失败：" + (ex.getMessage() == null
                            ? ex.getClass().getSimpleName() : ex.getMessage());
                }
            }
        };
    }
}
