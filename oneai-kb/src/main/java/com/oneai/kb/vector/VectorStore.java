package com.oneai.kb.vector;

import java.util.List;

/**
 * 向量存储抽象。实现必须强制 {@code tenantId} 过滤，隔离不同租户数据。
 */
public interface VectorStore {

    void upsert(List<VectorRecord> records);

    List<VectorMatch> search(String tenantId, List<String> kbIds, float[] queryVector, int topK);

    void deleteByDocument(String tenantId, String documentId);
}
