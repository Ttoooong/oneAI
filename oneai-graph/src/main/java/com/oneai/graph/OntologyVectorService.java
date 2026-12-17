package com.oneai.graph;

import com.oneai.ai.EmbeddingModel;
import com.oneai.contract.graph.GraphDtos.EntityVectorHit;
import com.oneai.contract.graph.GraphDtos.EntityVectorResponse;
import com.oneai.dal.entity.OntologyInstanceEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * 实体级语义检索：把实例（而不只是知识库分块）向量化，支持"意思相近"的实体召回。
 *
 * <p>与 {@code searchText LIKE} 的差别在于：关键词检索要求字面命中，
 * 用户问"漏油"时召回不到标题写着"渗油"的实例；向量检索按语义距离排序，能补上这类漏召回。</p>
 *
 * <p>索引按空间懒加载，实例写入/删除时失效重建。索引放在进程内：向量可由实例数据随时重算，
 * 落库反而会引入"数据改了向量没改"的不一致。</p>
 */
@Service
public class OntologyVectorService {

    private static final Logger log = LoggerFactory.getLogger(OntologyVectorService.class);

    /** 单空间参与向量化的实例上限，超出后只索引最近更新的部分。 */
    private static final int MAX_INDEXED_INSTANCES = 2000;
    /** 低于该余弦值的命中视为噪声。 */
    private static final double MIN_SCORE = 0.35;

    private final OntologyInstanceRepository instanceRepository;
    private final OntologyTypeRepository typeRepository;
    private final EmbeddingModel embeddingModel;

    private final Map<String, SpaceIndex> indexes = new ConcurrentHashMap<>();

    public OntologyVectorService(OntologyInstanceRepository instanceRepository,
                                 OntologyTypeRepository typeRepository,
                                 EmbeddingModel embeddingModel) {
        this.instanceRepository = instanceRepository;
        this.typeRepository = typeRepository;
        this.embeddingModel = embeddingModel;
    }

    private record IndexedInstance(String instanceId, String typeId, String typeApiName,
                                   String typeDisplayName, String title, String businessKey,
                                   float[] vector) {
    }

    private record SpaceIndex(List<IndexedInstance> entries, boolean truncated) {
    }

    /** 实例变更后调用，下次检索时重建。 */
    public void invalidate(String tenantId, String spaceId) {
        indexes.remove(cacheKey(tenantId, spaceId));
    }

    public EntityVectorResponse search(String tenantId, String spaceId, String query, String typeId, int topK) {
        String text = query == null ? "" : query.trim();
        if (text.isEmpty()) {
            return new EntityVectorResponse("", 0, List.of(), 0);
        }
        SpaceIndex index = indexes.computeIfAbsent(cacheKey(tenantId, spaceId),
                key -> build(tenantId, spaceId));
        if (index.entries().isEmpty()) {
            return new EntityVectorResponse(text, 0, List.of(), 0);
        }

        float[] queryVector;
        try {
            queryVector = embeddingModel.embedQuery(text);
        } catch (Exception e) {
            log.warn("实体向量检索失败：查询向量化异常", e);
            return new EntityVectorResponse(text, 0, List.of(), index.entries().size());
        }

        List<EntityVectorHit> hits = new ArrayList<>();
        for (IndexedInstance entry : index.entries()) {
            if (typeId != null && !typeId.isBlank() && !typeId.equals(entry.typeId())) {
                continue;
            }
            double score = cosine(queryVector, entry.vector());
            if (score < MIN_SCORE) {
                continue;
            }
            hits.add(new EntityVectorHit(entry.instanceId(), entry.typeId(), entry.typeApiName(),
                    entry.typeDisplayName(), entry.title(), entry.businessKey(), round(score)));
        }
        hits.sort(Comparator.comparingDouble(EntityVectorHit::score).reversed());
        int size = Math.max(1, Math.min(50, topK));
        List<EntityVectorHit> limited = hits.size() > size ? hits.subList(0, size) : hits;
        return new EntityVectorResponse(text, hits.size(), List.copyOf(limited), index.entries().size());
    }

    private SpaceIndex build(String tenantId, String spaceId) {
        long begin = System.currentTimeMillis();
        Map<String, OntologyTypeEntity> types = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            types.put(type.getId(), type);
        }
        List<OntologyInstanceEntity> instances = instanceRepository
                .findByTenantIdAndSpaceIdOrderByUpdatedAtDesc(tenantId, spaceId,
                        PageRequest.of(0, MAX_INDEXED_INSTANCES));
        boolean truncated = instances.size() >= MAX_INDEXED_INSTANCES;

        List<String> texts = new ArrayList<>(instances.size());
        List<OntologyInstanceEntity> candidates = new ArrayList<>(instances.size());
        for (OntologyInstanceEntity instance : instances) {
            String text = instance.getSearchText();
            if (text == null || text.isBlank()) {
                text = instance.getTitle();
            }
            if (text == null || text.isBlank()) {
                continue;
            }
            candidates.add(instance);
            texts.add(text.length() > 1000 ? text.substring(0, 1000) : text);
        }
        if (candidates.isEmpty()) {
            return new SpaceIndex(List.of(), truncated);
        }

        List<float[]> vectors;
        try {
            vectors = embeddingModel.embed(texts);
        } catch (Exception e) {
            log.warn("实体向量索引构建失败 space={}", spaceId, e);
            return new SpaceIndex(List.of(), truncated);
        }
        if (vectors.size() != candidates.size()) {
            log.warn("实体向量数量与实例数量不一致 space={}", spaceId);
            return new SpaceIndex(List.of(), truncated);
        }

        List<IndexedInstance> entries = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            OntologyInstanceEntity instance = candidates.get(i);
            OntologyTypeEntity type = types.get(instance.getTypeId());
            entries.add(new IndexedInstance(
                    instance.getId(),
                    instance.getTypeId(),
                    type == null ? "" : type.getApiName(),
                    type == null ? "" : type.getDisplayName(),
                    instance.getTitle(),
                    instance.getBusinessKey(),
                    vectors.get(i)));
        }
        log.debug("实体向量索引就绪 space={} size={} cost={}ms", spaceId, entries.size(),
                System.currentTimeMillis() - begin);
        return new SpaceIndex(List.copyOf(entries), truncated);
    }

    private String cacheKey(String tenantId, String spaceId) {
        return tenantId + "::" + spaceId;
    }

    private double cosine(float[] left, float[] right) {
        if (left == null || right == null) {
            return 0;
        }
        int length = Math.min(left.length, right.length);
        double dot = 0;
        double normLeft = 0;
        double normRight = 0;
        for (int i = 0; i < length; i++) {
            dot += left[i] * right[i];
            normLeft += left[i] * left[i];
            normRight += right[i] * right[i];
        }
        if (normLeft == 0 || normRight == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normLeft) * Math.sqrt(normRight));
    }

    private double round(double value) {
        return Math.round(value * 1000d) / 1000d;
    }
}
