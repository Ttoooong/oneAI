package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.AnnotationView;
import com.oneai.contract.kb.KbDtos.CreateAnnotationRequest;
import com.oneai.dal.entity.KbAnnotationEntity;
import com.oneai.dal.entity.KbChunkEntity;
import com.oneai.dal.repo.KbAnnotationRepository;
import com.oneai.dal.repo.KbChunkRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 标注纠错闭环：用户提交修正，管理员确认后写回分块并重建向量。
 */
@Service
public class KbAnnotationService {

    private final KbAnnotationRepository annotationRepository;
    private final KbChunkRepository chunkRepository;
    private final KbService kbService;

    public KbAnnotationService(KbAnnotationRepository annotationRepository,
                               KbChunkRepository chunkRepository, KbService kbService) {
        this.annotationRepository = annotationRepository;
        this.chunkRepository = chunkRepository;
        this.kbService = kbService;
    }

    @Transactional
    public AnnotationView create(String tenantId, String userId, String kbId,
                                 CreateAnnotationRequest request) {
        kbService.require(tenantId, kbId);
        KbChunkEntity chunk = chunkRepository.findById(request.chunkId())
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("分块不存在"));
        KbAnnotationEntity entity = new KbAnnotationEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setKbId(kbId);
        entity.setDocumentId(chunk.getDocumentId());
        entity.setChunkId(chunk.getId());
        entity.setQuestion(request.question() == null || request.question().isBlank()
                ? chunk.getQuestion() : request.question().strip());
        entity.setCorrection(request.correction());
        entity.setNote(request.note());
        entity.setStatus("PENDING");
        entity.setCreatedBy(userId);
        entity.setCreatedAt(Instant.now());
        annotationRepository.save(entity);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<AnnotationView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        return annotationRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(KbAnnotationService::toView)
                .toList();
    }

    /** 确认纠错：写回分块并重建向量，之后检索命中的就是修正后的内容。 */
    @Transactional
    public AnnotationView apply(String tenantId, String kbId, String annotationId) {
        KbAnnotationEntity entity = require(tenantId, kbId, annotationId);
        if (!"PENDING".equals(entity.getStatus())) {
            throw ApiException.conflict("该标注已处理");
        }
        kbService.applyAnnotation(tenantId, kbId, entity.getChunkId(), entity.getQuestion(),
                entity.getCorrection());
        entity.setStatus("APPLIED");
        entity.setAppliedAt(Instant.now());
        annotationRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public AnnotationView reject(String tenantId, String kbId, String annotationId) {
        KbAnnotationEntity entity = require(tenantId, kbId, annotationId);
        if (!"PENDING".equals(entity.getStatus())) {
            throw ApiException.conflict("该标注已处理");
        }
        entity.setStatus("REJECTED");
        entity.setAppliedAt(Instant.now());
        annotationRepository.save(entity);
        return toView(entity);
    }

    private KbAnnotationEntity require(String tenantId, String kbId, String annotationId) {
        return annotationRepository.findById(annotationId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("标注不存在"));
    }

    private static AnnotationView toView(KbAnnotationEntity entity) {
        return new AnnotationView(entity.getId(), entity.getKbId(), entity.getDocumentId(),
                entity.getChunkId(), entity.getQuestion(), entity.getCorrection(), entity.getNote(),
                entity.getStatus(), entity.getCreatedBy(), entity.getCreatedAt(), entity.getAppliedAt());
    }
}
