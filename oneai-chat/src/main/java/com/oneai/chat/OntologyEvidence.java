package com.oneai.chat;

import java.util.List;

/**
 * 一次回答用到的本体依据。
 *
 * @param spaceId    本体空间
 * @param traceId    推理轨迹 ID，可用 /ontology/traces/{id} 回看子图与事实
 * @param seedTitles 命中的种子实体
 * @param facts      拼进提示词的关系事实
 */
public record OntologyEvidence(
        String spaceId,
        String traceId,
        List<String> seedTitles,
        List<String> facts) {
}
