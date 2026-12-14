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
        if (text == null) {
            return List.of();
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < normalized.length()) {
            int hardEnd = Math.min(normalized.length(), start + maxChars);
            int end = pickCutPoint(normalized, start, hardEnd);
            String chunk = normalized.substring(start, end).strip();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end >= normalized.length()) {
                break;
            }
            int nextStart = Math.max(start + 1, end - overlapChars);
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
