package com.oneai.ai.agent;

import java.util.List;

/**
 * Agent 运行结果：最终回答 + 逐步轨迹 + 估算 token。
 */
public record AgentResult(String output, List<AgentStep> steps, int promptTokens, int completionTokens) {

    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
