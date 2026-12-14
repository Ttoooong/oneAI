package com.oneai.ai.fake;

import com.oneai.ai.EmbeddingModel;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地模拟向量模型：基于字符特征哈希，相同/重叠文本向量更接近，便于在无外部模型时验证检索链路。
 */
public class FakeEmbeddingModel implements EmbeddingModel {

    private final int dimension;

    public FakeEmbeddingModel(int dimension) {
        this.dimension = dimension;
    }

    @Override
    public String name() {
        return "fake-embedding";
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public List<float[]> embed(List<String> inputs) {
        List<float[]> result = new ArrayList<>(inputs.size());
        for (String input : inputs) {
            result.add(embedOne(input == null ? "" : input));
        }
        return result;
    }

    private float[] embedOne(String text) {
        float[] vector = new float[dimension];
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toLowerCase(text.charAt(i));
            if (Character.isWhitespace(ch)) {
                continue;
            }
            int index = Math.floorMod(31 * ch + 17, dimension);
            vector[index] += 1f;
        }
        double norm = 0;
        for (float value : vector) {
            norm += value * value;
        }
        if (norm > 0) {
            float scale = (float) (1.0 / Math.sqrt(norm));
            for (int i = 0; i < vector.length; i++) {
                vector[i] *= scale;
            }
        }
        return vector;
    }
}
