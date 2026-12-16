package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.contract.graph.GraphDtos.HistoryDto;
import com.oneai.dal.entity.OntologyHistoryEntity;
import com.oneai.dal.repo.OntologyHistoryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/**
 * 本体变更历史：每次类型、组、映射、实例的写操作都留一条快照，供追溯与回滚。
 */
@Service
public class OntologyHistoryService {

    private final OntologyHistoryRepository repository;
    private final ObjectMapper objectMapper;

    public OntologyHistoryService(OntologyHistoryRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * 记录一次变更。before/after 为可序列化对象，落库前转成 JSON。
     */
    public void record(String tenantId, String spaceId, String targetKind, String targetId,
                       String targetName, String action, Object before, Object after, String operatorId) {
        OntologyHistoryEntity entity = new OntologyHistoryEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setTargetKind(targetKind);
        entity.setTargetId(targetId);
        entity.setTargetName(truncate(targetName, 256));
        entity.setAction(action);
        entity.setBeforeJson(toJson(before));
        entity.setAfterJson(toJson(after));
        entity.setOperatorId(operatorId);
        entity.setCreatedAt(Instant.now());
        repository.save(entity);
    }

    public List<HistoryDto> list(String tenantId, String spaceId, int limit) {
        int size = Math.max(1, Math.min(200, limit));
        return repository.findByTenantIdAndSpaceIdOrderByCreatedAtDesc(tenantId, spaceId, PageRequest.of(0, size))
                .stream()
                .map(this::toDto)
                .toList();
    }

    public List<HistoryDto> listByTarget(String tenantId, String spaceId, String targetId) {
        return repository.findByTenantIdAndSpaceIdAndTargetIdOrderByCreatedAtDesc(tenantId, spaceId, targetId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    private HistoryDto toDto(OntologyHistoryEntity entity) {
        return new HistoryDto(
                entity.getId(),
                entity.getTargetKind(),
                entity.getTargetId(),
                entity.getTargetName(),
                entity.getAction(),
                fromJson(entity.getBeforeJson()),
                fromJson(entity.getAfterJson()),
                entity.getOperatorId(),
                entity.getCreatedAt());
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    private Map<String, Object> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
