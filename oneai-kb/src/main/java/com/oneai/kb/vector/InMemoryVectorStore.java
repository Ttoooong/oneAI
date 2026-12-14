package com.oneai.kb.vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内向量存储，用于本地开发与测试；生产由 Milvus 实现替换。
 */
public class InMemoryVectorStore implements VectorStore {

    private final Map<String, Map<String, VectorRecord>> byTenant = new ConcurrentHashMap<>();

    @Override
    public void upsert(List<VectorRecord> records) {
        for (VectorRecord record : records) {
            byTenant.computeIfAbsent(record.tenantId(), key -> new ConcurrentHashMap<>())
                    .put(record.chunkId(), record);
        }
    }

    @Override
    public List<VectorMatch> search(String tenantId, List<String> kbIds, float[] queryVector, int topK) {
        Map<String, VectorRecord> records = byTenant.get(tenantId);
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        List<VectorMatch> matches = new ArrayList<>();
        for (VectorRecord record : records.values()) {
            if (!kbIds.isEmpty() && !kbIds.contains(record.kbId())) {
                continue;
            }
            matches.add(new VectorMatch(record.chunkId(), cosine(queryVector, record.vector())));
        }
        matches.sort(Comparator.comparingDouble(VectorMatch::score).reversed());
        return matches.size() <= topK ? matches : matches.subList(0, topK);
    }

    @Override
    public void deleteByDocument(String tenantId, String documentId) {
        Map<String, VectorRecord> records = byTenant.get(tenantId);
        if (records == null) {
            return;
        }
        records.values().removeIf(record -> record.documentId().equals(documentId));
    }

    static double cosine(float[] left, float[] right) {
        int length = Math.min(left.length, right.length);
        double dot = 0;
        double normLeft = 0;
        double normRight = 0;
        for (int i = 0; i < length; i++) {
            dot += left[i] * right[i];
            normLeft += left[i] * left[i];
            normRight += right[i] * right[i];
        }
        if (normLeft == 0 || normRight == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normLeft) * Math.sqrt(normRight));
    }
}
