package com.oneai.graph.cypher;

import com.oneai.common.error.ApiException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Cypher 只读守卫：模型生成的语句必须先过这里，才允许交给图库执行。
 *
 * <p>为什么必须校验：模型输出不可信，一句 {@code MATCH (n) DELETE n} 就能清空整个图谱。
 * 这里采用"结构白名单 + 写操作黑名单 + 租户条件强制"三重校验：
 * 只允许以 MATCH 开头、包含 RETURN 的只读查询，必须使用 :OntologyInstance 标签，
 * 并且必须带 {@code $tenantId} 与 {@code $spaceId} 参数条件，防止越权读别的租户数据。</p>
 */
public final class CypherGuard {

    /** 出现即拒绝的写操作与副作用关键字。 */
    private static final List<String> FORBIDDEN = List.of(
            "CREATE", "MERGE", "DELETE", "DETACH", "SET", "REMOVE", "DROP", "FOREACH",
            "CALL", "LOAD", "PERIODIC", "ALTER", "GRANT", "DENY", "REVOKE",
            "APOC", "DBMS", "CONSTRAINT");

    private static final Pattern MULTI_STATEMENT = Pattern.compile(";\\s*\\S");
    private static final Pattern COMMENT = Pattern.compile("//|/\\*");

    private CypherGuard() {
    }

    /**
     * 校验并规范化语句。返回去掉代码围栏、首尾空白与结尾分号后的文本。
     *
     * @throws ApiException 校验不通过时抛出，message 直接面向用户
     */
    public static String validate(String rawCypher, int maxLimit) {
        if (rawCypher == null || rawCypher.isBlank()) {
            throw ApiException.validation("没有可执行的 Cypher 语句");
        }
        String cypher = stripFence(rawCypher.trim());
        if (cypher.endsWith(";")) {
            cypher = cypher.substring(0, cypher.length() - 1).trim();
        }
        if (cypher.isEmpty()) {
            throw ApiException.validation("Cypher 语句为空");
        }
        if (MULTI_STATEMENT.matcher(cypher).find()) {
            throw ApiException.validation("Cypher 只允许单条语句");
        }
        if (COMMENT.matcher(cypher).find()) {
            throw ApiException.validation("Cypher 不允许包含注释");
        }

        String upper = cypher.toUpperCase(Locale.ROOT);
        if (!upper.startsWith("MATCH") && !upper.startsWith("OPTIONAL MATCH")) {
            throw ApiException.validation("Cypher 必须以 MATCH 开头");
        }
        if (!upper.contains("RETURN")) {
            throw ApiException.validation("Cypher 必须包含 RETURN");
        }

        // 先剔除字符串字面量，避免属性值里的 "delete" 之类被误判为关键字
        String stripped = upper.replaceAll("'[^']*'", "''").replaceAll("\"[^\"]*\"", "\"\"");
        for (String keyword : FORBIDDEN) {
            if (Pattern.compile("\\b" + keyword + "\\b").matcher(stripped).find()) {
                throw ApiException.validation("Cypher 含写操作或副作用关键字，已被拒绝：" + keyword);
            }
        }
        if (!upper.contains(":ONTOLOGYINSTANCE")) {
            throw ApiException.validation("Cypher 必须使用 :OntologyInstance 标签");
        }
        if (!upper.contains("$TENANTID") || !upper.contains("$SPACEID")) {
            throw ApiException.validation("Cypher 必须包含 $tenantId 与 $spaceId 过滤条件");
        }

        return enforceLimit(cypher, maxLimit);
    }

    private static String stripFence(String cypher) {
        if (!cypher.startsWith("```")) {
            return cypher;
        }
        String body = cypher;
        int firstBreak = body.indexOf('\n');
        if (firstBreak > 0) {
            body = body.substring(firstBreak + 1);
        }
        int fenceEnd = body.lastIndexOf("```");
        if (fenceEnd >= 0) {
            body = body.substring(0, fenceEnd);
        }
        return body.trim();
    }

    /** 给没有 LIMIT 的查询补一个上限，防止一次拉回整张图。 */
    private static String enforceLimit(String cypher, int maxLimit) {
        String upper = cypher.toUpperCase(Locale.ROOT);
        if (upper.contains("LIMIT")) {
            return cypher;
        }
        return cypher + "\nLIMIT " + Math.max(1, Math.min(500, maxLimit));
    }
}
