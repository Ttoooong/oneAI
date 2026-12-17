package com.oneai.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 规则条件表达式：覆盖比较、逻辑组合、字符串匹配与空值判断。
 */
class RuleExpressionTest {

    @Test
    void 数值比较() {
        Map<String, Object> values = Map.of("torque", 120, "power", 7.5);
        assertThat(RuleExpression.evaluate("torque > 0", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque >= 120", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque < 100", values)).isFalse();
        assertThat(RuleExpression.evaluate("power = 7.5", values)).isTrue();
    }

    @Test
    void 逻辑组合与括号() {
        Map<String, Object> values = Map.of("torque", 120, "material", "45#钢");
        assertThat(RuleExpression.evaluate("torque > 100 AND material CONTAINS '钢'", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque > 999 OR material CONTAINS '钢'", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque > 999 AND (material CONTAINS '钢' OR torque > 0)", values))
                .isFalse();
    }

    @Test
    void 字符串与集合匹配() {
        Map<String, Object> values = Map.of("status", "ACTIVE", "level", "B");
        assertThat(RuleExpression.evaluate("status = 'ACTIVE'", values)).isTrue();
        assertThat(RuleExpression.evaluate("status STARTS WITH 'ACT'", values)).isTrue();
        assertThat(RuleExpression.evaluate("status ENDS WITH 'IVE'", values)).isTrue();
        assertThat(RuleExpression.evaluate("level IN ('A','B')", values)).isTrue();
        assertThat(RuleExpression.evaluate("level IN ('C')", values)).isFalse();
    }

    @Test
    void 空值判断与取反() {
        Map<String, Object> values = new java.util.HashMap<>();
        values.put("remark", "  ");
        values.put("torque", 10);
        assertThat(RuleExpression.evaluate("remark IS EMPTY", values)).isTrue();
        assertThat(RuleExpression.evaluate("remark IS NOT EMPTY", values)).isFalse();
        assertThat(RuleExpression.evaluate("NOT torque > 100", values)).isTrue();
    }

    @Test
    void 缺失字段视为不成立() {
        assertThat(RuleExpression.evaluate("unknown > 0", Map.of())).isFalse();
    }
}
