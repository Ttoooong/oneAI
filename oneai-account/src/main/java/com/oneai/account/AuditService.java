package com.oneai.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.text.Redactor;
import com.oneai.contract.audit.AuditDtos.AuditLogResponse;
import com.oneai.contract.audit.AuditDtos.AuditLogView;
import com.oneai.dal.entity.AuditLogEntity;
import com.oneai.dal.repo.AuditLogRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计服务：所有写操作与网关调用的可追责留痕。
 *
 * <p>审计失败不应影响业务主流程，因此写入异常只记录告警；详情经过脱敏处理。
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int MAX_LIMIT = 500;

    private final AuditLogRepository auditRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditRepository, ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.objectMapper = objectMapper;
    }

    public void record(String tenantId, String actorId, String action, String resource,
                       String resourceId, String requestId, Map<String, Object> detail) {
        try {
            AuditLogEntity entity = new AuditLogEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setTenantId(tenantId);
            entity.setActorId(actorId);
            entity.setAction(action);
            entity.setResource(resource);
            entity.setResourceId(resourceId);
            entity.setRequestId(requestId);
            entity.setDetail(detail == null || detail.isEmpty() ? null
                    : Redactor.redact(objectMapper.writeValueAsString(detail)));
            entity.setCreatedAt(Instant.now());
            auditRepository.save(entity);
        } catch (Exception ex) {
            log.warn("审计写入失败 action={} resource={}: {}", action, resource, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public AuditLogResponse list(String tenantId, Integer limit) {
        int size = limit == null || limit <= 0 ? 100 : Math.min(limit, MAX_LIMIT);
        List<AuditLogView> items = auditRepository
                .findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, size)).stream()
                .map(entity -> new AuditLogView(entity.getId(), entity.getActorId(),
                        entity.getAction(), entity.getResource(), entity.getResourceId(),
                        entity.getRequestId(), entity.getDetail(), entity.getCreatedAt()))
                .toList();
        return new AuditLogResponse(items);
    }
}
