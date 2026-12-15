package com.oneai.ai.agent;

/**
 * Agent 单步轨迹。
 *
 * <p>{@code type}: THOUGHT / TOOL_CALL / ANSWER。{@code ok=false} 表示该工具调用失败，
 * 失败原因会回填给模型，由模型决定重试或换路。
 */
public record AgentStep(int seq, String type, String thought, String toolName,
                        String arguments, String result, long latencyMs, boolean ok) {
}
