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
 * 标注纠错：记录人工修正，"应用"后写回分块并重算向量，形成数据回流闭环。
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

    @Transactional(readOnly = true)
    public List<AnnotationView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        return annotationRepository.findTop100ByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(KbAnnotationService::toView)
                .toList();
    }

    @Transactional
    public AnnotationView create(String tenantId, String userId, String kbId,
                                 CreateAnnotationRequest request) {
        kbService.require(tenantId, kbId);
        KbAnnotationEntity entity = new KbAnnotationEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setKbId(kbId);
        entity.setChunkId(request.chunkId());
        entity.setQuestion(request.question());
        entity.setCorrectedAnswer(request.correctedAnswer());
        entity.setStatus("PENDING");
        entity.setCreatedBy(userId);
        entity.setCreatedAt(Instant.now());
        if (request.chunkId() != null && !request.chunkId().isBlank()) {
            KbChunkEntity chunk = chunkRepository.findById(request.chunkId())
                    .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                    .orElseThrow(() -> ApiException.notFound("分块不存在"));
            entity.setDocumentId(chunk.getDocumentId());
            entity.setOriginalAnswer(chunk.getContent());
        }
        annotationRepository.save(entity);
        return toView(entity);
    }

    /** 应用纠错：把修正答案写回分块并重建向量。 */
    @Transactional
    public AnnotationView apply(String tenantId, String kbId, String annotationId) {
        KbAnnotationEntity entity = annotationRepository.findByIdAndTenantId(annotationId, tenantId);
        if (entity == null || !entity.getKbId().equals(kbId)) {
            throw ApiException.notFound("标注不存在");
        }
        if (entity.getChunkId() == null || entity.getChunkId().isBlank()) {
            throw ApiException.validation("该标注没有关联分块，无法回流");
        }
        if ("APPLIED".equals(entity.getStatus())) {
            throw ApiException.conflict("该标注已经应用过");
        }
        kbService.applyCorrection(tenantId, kbId, entity.getChunkId(), entity.getQuestion(),
                entity.getCorrectedAnswer());
        entity.setStatus("APPLIED");
        annotationRepository.save(entity);
        return toView(entity);
    }

    private static AnnotationView toView(KbAnnotationEntity entity) {
        return new AnnotationView(entity.getId(), entity.getKbId(), entity.getDocumentId(),
                entity.getChunkId(), entity.getQuestion(), entity.getOriginalAnswer(),
                entity.getCorrectedAnswer(), entity.getStatus(), entity.getCreatedAt());
    }
}
