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

    @Test
    void 不应产生内容完全相同的相邻块() {
        // 重叠窗口几乎覆盖整个块时，切出的内容可能与上一块完全相同。
        // 修复前这组参数会切出 11 块，其中多块内容一致。
        TextChunker chunker = new TextChunker(50, 45);
        String text = "句子一。        句子二。        句子三。        句子四。        句子五。        句子六。";
        List<String> chunks = chunker.split(text);

        assertThat(chunks).doesNotHaveDuplicates();
    }

    @Test
    void 应按传入的块大小切分() {
        TextChunker chunker = new TextChunker(100, 20);
        String text = "第一句话。".repeat(60);
        List<String> chunks = chunker.split(text, 60, 10);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.length()).isLessThanOrEqualTo(60));
    }
}
