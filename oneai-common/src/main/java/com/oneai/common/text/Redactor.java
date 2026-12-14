package com.oneai.common.text;

import java.util.regex.Pattern;

/**
 * 日志与错误信息脱敏。
 */
public final class Redactor {

    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._\\-+/=]+");
    private static final Pattern SECRET_QUERY =
            Pattern.compile("(?i)([?&](?:token|api_key|apikey|secret|signature)=)[^&\\s]+");

    private Redactor() {
    }

    public static String redact(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = BEARER.matcher(text).replaceAll("$1***");
        return SECRET_QUERY.matcher(result).replaceAll("$1***");
    }
}
