package com.oneai.kb.vector;

/**
 * 向量检索命中项，{@code score} 为余弦相似度（越大越相关）。
 */
public record VectorMatch(String chunkId, double score) {
}
