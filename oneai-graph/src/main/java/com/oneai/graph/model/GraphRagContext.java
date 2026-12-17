package com.oneai.graph.model;

import com.oneai.contract.graph.GraphDtos.GraphSlice;
import java.util.List;

/**
 * GraphRAG 上下文：图检索的中间结果，交给对话层拼进提示词。
 */
public record GraphRagContext(
        boolean hit,
        List<String> seedTitles,
        GraphSlice slice,
        /** 已渲染好的事实文本，直接可拼进 system prompt。 */
        String text,
        /** 结构化事实行，前端可展示"本次用到的本体依据"。 */
        List<String> facts,
        /** 本次检索的轨迹 ID，命中时非空，用于把回答和依据关联起来。 */
        String traceId) {

    public static GraphRagContext empty() {
        return new GraphRagContext(false, List.of(), new GraphSlice(List.of(), List.of(), List.of(), false),
                "", List.of(), null);
    }
}
