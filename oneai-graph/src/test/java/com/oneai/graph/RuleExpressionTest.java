package com.oneai.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

    @Test
    void 支持算术与优先级() {
        Map<String, Object> values = Map.of("torque", 120, "factor", 1.2);
        assertThat(RuleExpression.evaluate("torque * factor > 140", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque + 10 * 2 = 140", values)).isTrue();
        assertThat(RuleExpression.evaluate("(torque + 10) * 2 = 260", values)).isTrue();
        assertThat(RuleExpression.evaluate("torque / 0 > 1", values)).isFalse();
    }

    @Test
    void 支持跨关系LINK与属性访问() {
        Map<String, Object> values = Map.of("torque", 100);
        Map<String, Object> motor = Map.of("power", 120, "title", "电机 A");
        RuleExpression.LinkResolver resolver = (relation, type) ->
                "AdaptiveTo".equals(relation) ? List.of(motor) : List.of();

        assertThat(RuleExpression.evaluate("LINK(AdaptiveTo).power >= torque", values, resolver)).isTrue();
        assertThat(RuleExpression.evaluate("LINK(AdaptiveTo).power * 1.2 >= torque", values, resolver)).isTrue();
        assertThat(RuleExpression.evaluate("LINK(AdaptiveTo, Motor).power > 200", values, resolver)).isFalse();
        assertThat(RuleExpression.evaluate("LINK(Unknown).power > 0", values, resolver)).isFalse();
    }

    @Test
    void LINK多值时任一满足即可() {
        RuleExpression.LinkResolver resolver = (relation, type) -> List.of(
                Map.of("power", 30),
                Map.of("power", 200));
        assertThat(RuleExpression.evaluate("LINK(AdaptiveTo).power >= 150", Map.of(), resolver)).isTrue();
        assertThat(RuleExpression.evaluate("LINK(AdaptiveTo).power >= 300", Map.of(), resolver)).isFalse();
    }
}
