package com.oneai.ai.agent;

import java.util.Map;

/**
 * 工具执行器。返回值会作为工具结果回填给模型，因此必须是可读文本。
 */
@FunctionalInterface
public interface ToolInvoker {

    String invoke(Map<String, Object> arguments) throws Exception;
}
