package com.oneai.graph.model;

import com.oneai.contract.graph.GraphDtos.ActionSpec;
import com.oneai.contract.graph.GraphDtos.FunctionSpec;
import com.oneai.contract.graph.GraphDtos.ProcessSpec;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.contract.graph.GraphDtos.RelationSpec;
import com.oneai.contract.graph.GraphDtos.ResponsibilitySpec;
import com.oneai.contract.graph.GraphDtos.RuleSpec;
import java.util.List;

/**
 * 类型定义的落库形态：把七类 spec 收进一个 JSON 对象，按 kind 取用对应字段。
 *
 * <p>除对象/关系的结构描述外，还承载业务规则、组织职责与流程逻辑三个治理维度，
 * 让本体既是"数据字典"，也是"业务约束与职责说明"。</p>
 */
public record TypeDefinition(
        List<PropertyDef> properties,
        RelationSpec relationSpec,
        ActionSpec actionSpec,
        FunctionSpec functionSpec,
        RuleSpec ruleSpec,
        ResponsibilitySpec responsibilitySpec,
        ProcessSpec processSpec) {

    public static TypeDefinition empty() {
        return new TypeDefinition(List.of(), null, null, null, null, null, null);
    }

    public List<PropertyDef> propertiesOrEmpty() {
        return properties == null ? List.of() : properties;
    }
}
