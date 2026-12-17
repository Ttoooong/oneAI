package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.contract.graph.GraphDtos.TraceDetailDto;
import com.oneai.contract.graph.GraphDtos.TraceDto;
import com.oneai.dal.entity.OntologyTraceEntity;
import com.oneai.dal.repo.OntologyTraceRepository;
import com.oneai.graph.model.GraphRagContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * 推理路径追溯：把每次图检索的"当时的依据"落库，回答"这条结论从哪来"。
 *
 * <p>GraphRAG 的证据只在运行时存在，对话结束后就丢了。追溯面板需要能回看：
 * 命中哪些种子实体、沿哪些关系走了几跳、拼给模型的事实有哪些。
 * 因此快照存的是完整子图 JSON，而不是实例 ID 引用——图谱后续被改动也不影响还原。</p>
 */
@Service
public class OntologyTraceService {

    private static final Logger log = LoggerFactory.getLogger(OntologyTraceService.class);

    /** 单空间保留的轨迹条数上限，超出后按时间淘汰。 */
    private static final int MAX_TRACES_PER_SPACE = 500;
    private static final int PRUNE_BATCH = 100;
    private static final int MAX_TEXT_CHARS = 20000;

    private final OntologyTraceRepository traceRepository;
    private final ObjectMapper objectMapper;

    public OntologyTraceService(OntologyTraceRepository traceRepository, ObjectMapper objectMapper) {
        this.traceRepository = traceRepository;
        this.objectMapper = objectMapper;
    }

    public void record(String tenantId, String spaceId, String query, String origin,
                       GraphRagContext context, long elapsedMs) {
        if (context == null || !context.hit()) {
            return;
        }
        try {
            OntologyTraceEntity entity = new OntologyTraceEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setTenantId(tenantId);
            entity.setSpaceId(spaceId);
            entity.setQuery(truncate(query == null ? "" : query, 1024));
            entity.setOrigin(origin == null || origin.isBlank() ? "MANUAL" : origin.toUpperCase());
            entity.setSeedTitlesJson(writeJson(context.seedTitles()));
            entity.setSliceJson(writeJson(context.slice()));
            entity.setFactsJson(writeJson(context.facts()));
            entity.setText(truncate(context.text(), MAX_TEXT_CHARS));
            entity.setNodeCount(context.slice() == null ? 0 : context.slice().nodes().size());
            entity.setEdgeCount(context.slice() == null ? 0 : context.slice().edges().size());
            entity.setFactCount(context.facts() == null ? 0 : context.facts().size());
            entity.setElapsedMs(elapsedMs);
            entity.setCreatedAt(Instant.now());
            traceRepository.save(entity);
            pruneIfNeeded(tenantId, spaceId);
        } catch (Exception e) {
            // 追溯失败不影响检索主流程
            log.warn("记录推理轨迹失败 space={}", spaceId, e);
        }
    }

    public List<TraceDto> list(String tenantId, String spaceId, int limit) {
        int size = Math.max(1, Math.min(200, limit));
        return traceRepository.findByTenantIdAndSpaceIdOrderByCreatedAtDesc(tenantId, spaceId,
                        PageRequest.of(0, size))
                .stream()
                .map(this::toSummary)
                .toList();
    }

    public TraceDetailDto detail(String tenantId, String traceId) {
        OntologyTraceEntity entity = traceRepository.findByIdAndTenantId(traceId, tenantId)
                .orElseThrow(() -> ApiException.notFound("推理轨迹不存在"));
        GraphSlice slice = readJson(entity.getSliceJson(), new TypeReference<GraphSlice>() {
        }, new GraphSlice(List.of(), List.of(), List.of(), false));
        List<String> facts = readJson(entity.getFactsJson(), new TypeReference<List<String>>() {
        }, List.of());
        return new TraceDetailDto(toSummary(entity), slice, facts,
                entity.getText() == null ? "" : entity.getText());
    }

    public void clear(String tenantId, String spaceId) {
        traceRepository.deleteByTenantIdAndSpaceId(tenantId, spaceId);
    }

    private void pruneIfNeeded(String tenantId, String spaceId) {
        long count = traceRepository.countByTenantIdAndSpaceId(tenantId, spaceId);
        if (count <= MAX_TRACES_PER_SPACE) {
            return;
        }
        List<OntologyTraceEntity> oldest = traceRepository
                .findByTenantIdAndSpaceIdOrderByCreatedAtAsc(tenantId, spaceId, PageRequest.of(0, PRUNE_BATCH));
        traceRepository.deleteAll(oldest);
    }

    private TraceDto toSummary(OntologyTraceEntity entity) {
        List<String> seeds = readJson(entity.getSeedTitlesJson(), new TypeReference<List<String>>() {
        }, List.of());
        return new TraceDto(
                entity.getId(),
                entity.getSpaceId(),
                entity.getQuery(),
                seeds,
                entity.getNodeCount(),
                entity.getEdgeCount(),
                entity.getFactCount(),
                entity.getOrigin(),
                entity.getElapsedMs(),
                entity.getCreatedAt());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "null";
        }
    }

    private <T> T readJson(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            return fallback;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
