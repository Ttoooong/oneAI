package com.oneai.modelgateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.dal.entity.ModelDefinitionEntity;
import com.oneai.dal.entity.ModelProviderEntity;
import com.oneai.dal.entity.ModelRouteEntity;
import com.oneai.dal.repo.ModelDefinitionRepository;
import com.oneai.dal.repo.ModelProviderRepository;
import com.oneai.dal.repo.ModelRouteRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * 路由解析：优先级 / 权重排序、停用过滤、未命中回退。
 */
class ModelRouterTest {

    private final ModelRouteRepository routeRepository = Mockito.mock(ModelRouteRepository.class);
    private final ModelDefinitionRepository definitionRepository =
            Mockito.mock(ModelDefinitionRepository.class);
    private final ModelProviderRepository providerRepository =
            Mockito.mock(ModelProviderRepository.class);
    private final ModelRouter router = new ModelRouter(routeRepository, definitionRepository,
            providerRepository, new ObjectMapper());

    @Test
    void 按优先级升序解析并在停用时跳过() {
        route("t1", "smart", "PRIORITY",
                "[{\"modelId\":\"m-high\",\"priority\":5,\"weight\":100},"
                        + "{\"modelId\":\"m-low\",\"priority\":1,\"weight\":100},"
                        + "{\"modelId\":\"m-off\",\"priority\":2,\"weight\":100}]");
        definition("m-high", "p1", "gpt-4o", true);
        definition("m-low", "p1", "gpt-4o-mini", true);
        definition("m-off", "p1", "retired", false);
        provider("p1", true);

        List<RouteCandidate> candidates = router.resolve("t1", "smart");

        assertThat(candidates).extracting(c -> c.definition().getModelKey())
                .containsExactly("gpt-4o-mini", "gpt-4o");
    }

    @Test
    void 权重策略按权重降序() {
        route("t1", "balanced", "WEIGHTED",
                "[{\"modelId\":\"m-a\",\"priority\":1,\"weight\":10},"
                        + "{\"modelId\":\"m-b\",\"priority\":2,\"weight\":90}]");
        definition("m-a", "p1", "a", true);
        definition("m-b", "p1", "b", true);
        provider("p1", true);

        assertThat(router.resolve("t1", "balanced"))
                .extracting(c -> c.definition().getModelKey())
                .containsExactly("b", "a");
    }

    @Test
    void 未配置路由返回空列表() {
        Mockito.when(routeRepository.findFirstByTenantIdAndAliasAndEnabledTrue("t1", "unknown"))
                .thenReturn(Optional.empty());
        assertThat(router.resolve("t1", "unknown")).isEmpty();
        assertThat(router.resolve("t1", null)).isEmpty();
    }

    @Test
    void 供应商停用后目标被过滤() {
        route("t1", "smart", "PRIORITY", "[{\"modelId\":\"m1\",\"priority\":1,\"weight\":100}]");
        definition("m1", "p1", "gpt-4o", true);
        provider("p1", false);

        assertThat(router.resolve("t1", "smart")).isEmpty();
    }

    private void route(String tenantId, String alias, String strategy, String targets) {
        ModelRouteEntity entity = new ModelRouteEntity();
        entity.setTenantId(tenantId);
        entity.setAlias(alias);
        entity.setStrategy(strategy);
        entity.setTargets(targets);
        entity.setEnabled(true);
        Mockito.when(routeRepository.findFirstByTenantIdAndAliasAndEnabledTrue(tenantId, alias))
                .thenReturn(Optional.of(entity));
    }

    private void definition(String id, String providerId, String modelKey, boolean enabled) {
        ModelDefinitionEntity entity = new ModelDefinitionEntity();
        entity.setId(id);
        entity.setProviderId(providerId);
        entity.setModelKey(modelKey);
        entity.setEnabled(enabled);
        Mockito.when(definitionRepository.findByIdAndTenantId(id, "t1"))
                .thenReturn(Optional.of(entity));
    }

    private void provider(String id, boolean enabled) {
        ModelProviderEntity entity = new ModelProviderEntity();
        entity.setId(id);
        entity.setName("provider-" + id);
        entity.setProtocol("fake");
        entity.setEnabled(enabled);
        Mockito.when(providerRepository.findByIdAndTenantId(id, "t1"))
                .thenReturn(Optional.of(entity));
    }
}
