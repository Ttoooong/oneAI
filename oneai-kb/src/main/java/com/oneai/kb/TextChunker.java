package com.oneai.kb;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本切分器。按标点优先、长度兜底的策略切块，并保留尾部重叠，避免语义被截断。
 */
public class TextChunker {

    private static final String SENTENCE_ENDS = "。！？；!?;\n";

    private final int maxChars;
    private final int overlapChars;

    public TextChunker(int maxChars, int overlapChars) {
        if (maxChars < 50) {
            throw new IllegalArgumentException("maxChars must be >= 50");
        }
        if (overlapChars < 0 || overlapChars >= maxChars) {
            throw new IllegalArgumentException("overlapChars must be in [0, maxChars)");
        }
        this.maxChars = maxChars;
        this.overlapChars = overlapChars;
    }

    public List<String> split(String text) {
        return split(text, maxChars, overlapChars);
    }

    /**
     * 用给定的块大小与重叠量切分。
     *
     * <p>知识库可以按库配置分块参数，不能只吃全局默认值。
     */
    public List<String> split(String text, int size, int overlap) {
        if (text == null) {
            return List.of();
        }
        if (size < 50) {
            throw new IllegalArgumentException("maxChars must be >= 50");
        }
        if (overlap < 0 || overlap >= size) {
            throw new IllegalArgumentException("overlapChars must be in [0, maxChars)");
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        List<String> chunks = new ArrayList<>();
        String lastChunk = null;
        int start = 0;
        while (start < normalized.length()) {
            int hardEnd = Math.min(normalized.length(), start + size);
            int end = pickCutPoint(normalized, start, hardEnd);
            String chunk = normalized.substring(start, end).strip();
            // 重叠窗口落在空白上时，切出的内容可能与上一块完全相同；
            // 重复块会让向量库里出现重复记录，也会让融合评分被抬高。
            if (!chunk.isEmpty() && !chunk.equals(lastChunk)) {
                chunks.add(chunk);
                lastChunk = chunk;
            }
            if (end >= normalized.length()) {
                break;
            }
            int nextStart = Math.max(start + 1, end - overlap);
            start = nextStart;
        }
        return chunks;
    }

    /** 在窗口内尽量切在句末标点之后，否则宁可硬切也不越过窗口。 */
    private static int pickCutPoint(String text, int start, int hardEnd) {
        int minEnd = Math.min(hardEnd, start + Math.max(1, (hardEnd - start) / 2));
        for (int i = hardEnd - 1; i >= minEnd; i--) {
            if (SENTENCE_ENDS.indexOf(text.charAt(i)) >= 0) {
                return i + 1;
            }
        }
        return hardEnd;
    }
}
