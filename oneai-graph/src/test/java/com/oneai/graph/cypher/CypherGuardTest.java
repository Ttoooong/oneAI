package com.oneai.graph.cypher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneai.common.error.ApiException;
import org.junit.jupiter.api.Test;

/**
 * 只读守卫是安全边界：任何写操作、跨租户访问、多语句都必须被拒绝。
 */
class CypherGuardTest {

    private static final String SAFE = "MATCH (n:OntologyInstance) "
            + "WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId AND n.title CONTAINS '泵' "
            + "RETURN n.title AS 名称 LIMIT 5";

    @Test
    void 合法只读查询应通过并保留原语句() {
        assertThat(CypherGuard.validate(SAFE, 50)).isEqualTo(SAFE);
    }

    @Test
    void 缺少LIMIT时自动补上限() {
        String cypher = "MATCH (n:OntologyInstance) "
                + "WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId RETURN n.title";
        assertThat(CypherGuard.validate(cypher, 20)).endsWith("LIMIT 20");
    }

    @Test
    void 拒绝写操作() {
        assertThatThrownBy(() -> CypherGuard.validate(
                "MATCH (n:OntologyInstance) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId "
                        + "DELETE n RETURN n", 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("DELETE");
        assertThatThrownBy(() -> CypherGuard.validate(
                "MATCH (n:OntologyInstance) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId "
                        + "SET n.title = 'x' RETURN n", 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("SET");
    }

    @Test
    void 拒绝缺少租户条件的查询() {
        assertThatThrownBy(() -> CypherGuard.validate(
                "MATCH (n:OntologyInstance) RETURN n.title", 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("$tenantId");
    }

    @Test
    void 拒绝多语句与注释() {
        assertThatThrownBy(() -> CypherGuard.validate(SAFE + "; MATCH (n:OntologyInstance) RETURN n", 10))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> CypherGuard.validate(
                "MATCH (n:OntologyInstance) // 注释\nWHERE n.tenantId = $tenantId "
                        + "AND n.spaceId = $spaceId RETURN n", 10))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void 拒绝非本体标签() {
        assertThatThrownBy(() -> CypherGuard.validate(
                "MATCH (n:Secret) WHERE n.tenantId = $tenantId AND n.spaceId = $spaceId RETURN n", 10))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("OntologyInstance");
    }

    @Test
    void 会剥掉代码围栏() {
        String fenced = "```cypher\n" + SAFE + "\n```";
        assertThat(CypherGuard.validate(fenced, 50)).isEqualTo(SAFE);
    }
}
