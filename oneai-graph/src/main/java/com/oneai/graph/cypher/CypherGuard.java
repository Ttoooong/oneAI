package com.oneai.graph.cypher;

import com.oneai.common.error.ApiException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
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
    /** 节点模式：(变量:OntologyInstance)，变量可为空。 */
    private static final Pattern NODE = Pattern.compile(
            "\\(\\s*([A-Za-z_]\\w*)?\\s*:\\s*OntologyInstance\\s*\\)", Pattern.CASE_INSENSITIVE);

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

        validateTenantIsolation(cypher, stripped);
        return enforceLimit(cypher, maxLimit);
    }

    /**
     * 校验租户隔离的「结构」而不只是「出现过参数」。
     *
     * <p>只检查 {@code $tenantId} / {@code $spaceId} 是否出现是不够的：
     * {@code WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId OR true}
     * 会让整个条件恒真，在 Neo4j 上直接读到别的租户。因此这里要求：</p>
     *
     * <ul>
     *   <li>必须存在 WHERE，且位于 MATCH 与 RETURN 之间；</li>
     *   <li>禁止 OR、WITH、UNWIND——它们能让已写好的过滤条件失效或重绑定变量；</li>
     *   <li>MATCH 里每个节点变量都必须显式带 {@code tenantId = $tenantId} 与
     *       {@code spaceId = $spaceId}，匿名节点直接拒绝。</li>
     * </ul>
     *
     * <p>在「只有 AND 合取」的前提下，"每个变量都带两条等值条件" 等价于
     * 整个查询结果必然落在当前租户与空间内。</p>
     */
    private static void validateTenantIsolation(String cypher, String stripped) {
        // 先拦住能破坏合取语义的写法
        for (String keyword : List.of("OR", "UNWIND")) {
            if (Pattern.compile("\\b" + keyword + "\\b").matcher(stripped).find()) {
                throw ApiException.validation("Cypher 不允许使用 " + keyword
                        + "：会绕过租户隔离，请改为全部用 AND 连接的条件");
            }
        }
        // WITH 子句能重绑定变量、丢掉已有过滤；但 STARTS WITH / ENDS WITH 是合法运算符，先剔除再判
        String withoutStringOps = stripped.replace("STARTS WITH", "STARTS").replace("ENDS WITH", "ENDS");
        if (Pattern.compile("\\bWITH\\b").matcher(withoutStringOps).find()) {
            throw ApiException.validation("Cypher 不允许使用 WITH 子句：会绕过租户隔离");
        }

        int whereIndex = stripped.indexOf(" WHERE ");
        int returnIndex = stripped.indexOf(" RETURN ");
        if (whereIndex < 0) {
            throw ApiException.validation("Cypher 必须包含 WHERE 租户过滤条件");
        }
        if (returnIndex >= 0 && returnIndex < whereIndex) {
            throw ApiException.validation("Cypher 的 WHERE 必须写在 RETURN 之前");
        }
        String whereClause = returnIndex > whereIndex
                ? stripped.substring(whereIndex, returnIndex)
                : stripped.substring(whereIndex);

        Matcher nodeMatcher = NODE.matcher(cypher);
        int nodes = 0;
        while (nodeMatcher.find()) {
            String variable = nodeMatcher.group(1);
            if (variable == null || variable.isBlank()) {
                throw ApiException.validation("Cypher 的每个节点都必须命名，并显式过滤租户与空间");
            }
            nodes++;
            if (!Pattern.compile("\\b" + Pattern.quote(variable) + "\\s*\\.\\s*TENANTID\\s*=\\s*\\$TENANTID",
                    Pattern.CASE_INSENSITIVE).matcher(whereClause).find()
                    || !Pattern.compile("\\b" + Pattern.quote(variable) + "\\s*\\.\\s*SPACEID\\s*=\\s*\\$SPACEID",
                    Pattern.CASE_INSENSITIVE).matcher(whereClause).find()) {
                throw ApiException.validation("节点变量 " + variable
                        + " 缺少租户过滤条件：必须写成 " + variable + ".tenantId = $tenantId 且 "
                        + variable + ".spaceId = $spaceId");
            }
        }
        if (nodes == 0) {
            throw ApiException.validation("Cypher 必须包含 (:OntologyInstance) 节点模式");
        }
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
