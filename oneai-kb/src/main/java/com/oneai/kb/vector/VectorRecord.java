package com.oneai.kb.vector;

/**
 * 待写入向量库的分块向量。
 */
public record VectorRecord(String chunkId, String tenantId, String kbId, String documentId,
                           float[] vector) {
}
