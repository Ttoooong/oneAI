package com.oneai.kb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.dal.storage.LocalObjectStorage;
import com.oneai.dal.storage.ObjectStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 知识库装配：切分器参数与对象存储实现。
 */
@Configuration
public class KbConfig {

    @Bean
    public TextChunker textChunker(
            @Value("${oneai.kb.chunk.max-chars:600}") int maxChars,
            @Value("${oneai.kb.chunk.overlap-chars:80}") int overlapChars) {
        return new TextChunker(maxChars, overlapChars);
    }

    @Bean
    @ConditionalOnProperty(name = "oneai.storage.type", havingValue = "local", matchIfMissing = true)
    public ObjectStorage localObjectStorage(
            @Value("${oneai.storage.local.root:./data/files}") String root) {
        return new LocalObjectStorage(java.nio.file.Paths.get(root));
    }
}
