package com.oneai.common.sse;

/**
 * SSE 帧构造。事件类型由 oneAI 自有协议定义：
 * {@code citations} / {@code step} / {@code tool_call} / {@code tool_result} / {@code delta} / {@code done} / {@code error}。
 *
 * <p>新增事件向后兼容：老客户端只监听 citations / delta / done 即可正常工作。
 */
public final class Sse {

    public static final String EVENT_CITATIONS = "citations";
    /** 本体依据：本次回答用到的实体与关系事实，附带推理轨迹 ID。 */
    public static final String EVENT_ONTOLOGY = "ontology";
    public static final String EVENT_STEP = "step";
    public static final String EVENT_TOOL_CALL = "tool_call";
    public static final String EVENT_TOOL_RESULT = "tool_result";
    public static final String EVENT_DELTA = "delta";
    public static final String EVENT_DONE = "done";
    public static final String EVENT_ERROR = "error";

    private Sse() {
    }

    public static String frame(String event, String data) {
        StringBuilder sb = new StringBuilder();
        if (event != null && !event.isBlank()) {
            sb.append("event: ").append(event).append('\n');
        }
        String payload = data == null ? "" : data;
        for (String line : payload.split("\n", -1)) {
            sb.append("data: ").append(line).append('\n');
        }
        return sb.append('\n').toString();
    }
}
