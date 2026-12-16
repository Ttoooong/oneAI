package com.oneai.ai.springai;

import com.oneai.ai.EmbeddingModel;
import java.util.List;

/**
 * Spring AI 向量化适配器。
 *
 * <p>Spring AI 的 EmbeddingModel 没有 query/document 双编码空间的概念，
 * 因此 {@link #embedQuery(String)} 默认走同一实现；需要区分的厂商（如 MiniMax）
 * 继续使用各自的适配器，不要在这里做特判。
 */
public class SpringAiEmbeddingModel implements EmbeddingModel {

    private final org.springframework.ai.embedding.EmbeddingModel delegate;
    private final String modelName;
    private final int dimension;

    public SpringAiEmbeddingModel(org.springframework.ai.embedding.EmbeddingModel delegate,
                                  String modelName, int dimension) {
        this.delegate = delegate;
        this.modelName = modelName;
        this.dimension = dimension;
    }

    @Override
    public String name() {
        return modelName;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        return delegate.embed(inputs);
    }

    @Override
    public float[] embedQuery(String query) {
        return delegate.embed(query);
    }
}
