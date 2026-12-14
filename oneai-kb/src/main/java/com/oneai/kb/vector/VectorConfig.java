package com.oneai.kb.vector;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.kb.vector.InMemoryVectorStore;
import com.oneai.kb.vector.MilvusRestVectorStore;
import com.oneai.kb.vector.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 向量存储装配。
 */
@Configuration
public class VectorConfig {

    @Bean
    @ConditionalOnProperty(name = "oneai.vector.store", havingValue = "memory", matchIfMissing = true)
    public VectorStore inMemoryVectorStore() {
        return new InMemoryVectorStore();
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.vector.store", havingValue = "milvus")
    public VectorStore milvusVectorStore(
            ObjectMapper objectMapper,
            @Value("${oneai.vector.milvus.base-url}") String baseUrl,
            @Value("${oneai.vector.milvus.token:}") String token,
            @Value("${oneai.vector.milvus.collection:oneai_chunk_vectors}") String collection,
            @Value("${oneai.vector.milvus.dimension:64}") int dimension) {
        return new MilvusRestVectorStore(objectMapper, baseUrl, token, collection, dimension);
    }
}
