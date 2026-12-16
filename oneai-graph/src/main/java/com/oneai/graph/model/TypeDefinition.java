package com.oneai.graph.model;

import com.oneai.contract.graph.GraphDtos.ActionSpec;
import com.oneai.contract.graph.GraphDtos.FunctionSpec;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.contract.graph.GraphDtos.RelationSpec;
import java.util.List;

/**
 * 类型定义的落库形态：把四类 spec 收进一个 JSON 对象，按 kind 取用对应字段。
 */
public record TypeDefinition(
        List<PropertyDef> properties,
        RelationSpec relationSpec,
        ActionSpec actionSpec,
        FunctionSpec functionSpec) {

    public static TypeDefinition empty() {
        return new TypeDefinition(List.of(), null, null, null);
    }

    public List<PropertyDef> propertiesOrEmpty() {
        return properties == null ? List.of() : properties;
    }
}
