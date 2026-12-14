package com.oneai.ai;

import java.util.List;

/**
 * 向量化模型抽象。
 */
public interface EmbeddingModel {

    String name();

    int dimension();

    /**
     * 批量向量化，返回顺序与入参一致。
     */
    List<float[]> embed(List<String> inputs);

    /**
     * 查询向量化。部分模型对「文档」与「查询」使用不同的编码空间，检索时应走这里。
     */
    default float[] embedQuery(String query) {
        return embed(List.of(query)).get(0);
    }
}
