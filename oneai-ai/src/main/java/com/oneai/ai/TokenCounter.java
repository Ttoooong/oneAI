package com.oneai.ai;

/**
 * 轻量 token 估算：中日韩字符按 1 个 token，其余按约 4 字符 1 个 token。
 *
 * <p>用于配额与上下文窗口估算，不追求与具体模型分词器逐 token 一致。
 */
public final class TokenCounter {

    private TokenCounter() {
    }

    public static int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (isCjk(ch)) {
                cjk++;
            } else if (!Character.isWhitespace(ch)) {
                other++;
            }
        }
        return cjk + (other + 3) / 4;
    }

    private static boolean isCjk(char ch) {
        return (ch >= 0x4E00 && ch <= 0x9FFF)
                || (ch >= 0x3400 && ch <= 0x4DBF)
                || (ch >= 0x3040 && ch <= 0x30FF)
                || (ch >= 0xAC00 && ch <= 0xD7AF);
    }
}
