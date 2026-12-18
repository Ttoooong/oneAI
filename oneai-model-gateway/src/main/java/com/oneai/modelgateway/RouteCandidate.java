package com.oneai.modelgateway;

import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.ModelProviderEntity;

/**
 * 一次路由解析出的候选目标：别名 + 模型定义 + 供应商。
 */
public record RouteCandidate(String alias, ModelDefinitionEntity definition,
                             ModelProviderEntity provider) {

    public String breakerKey() {
        return provider.getId() + ":" + definition.getModelKey();
    }

    public String label() {
        return definition.getModelKey() + "（" + provider.getName() + "）";
    }
}
