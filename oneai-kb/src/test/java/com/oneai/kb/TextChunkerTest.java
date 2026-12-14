package com.oneai.kb;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class TextChunkerTest {

    @Test
    void 长文本应被切成多块且不超过上限() {
        TextChunker chunker = new TextChunker(100, 20);
        String text = "第一句话。".repeat(60);
        List<String> chunks = chunker.split(text);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.length()).isLessThanOrEqualTo(100));
    }

    @Test
    void 短文本应保持单块() {
        TextChunker chunker = new TextChunker(100, 10);
        assertThat(chunker.split("只有一句话。")).containsExactly("只有一句话。");
    }

    @Test
    void 相邻块应有重叠内容() {
        TextChunker chunker = new TextChunker(50, 10);
        String text = "abcdefghij".repeat(12);
        List<String> chunks = chunker.split(text);

        assertThat(chunks).hasSizeGreaterThan(1);
        String firstTail = chunks.get(0).substring(chunks.get(0).length() - 5);
        assertThat(chunks.get(1)).contains(firstTail);
    }

    @Test
    void 空文本返回空列表() {
        TextChunker chunker = new TextChunker(100, 10);
        assertThat(chunker.split(null)).isEmpty();
        assertThat(chunker.split("   ")).isEmpty();
    }
}
