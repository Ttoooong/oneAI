package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.CreateWebSourceRequest;
import com.oneai.contract.kb.KbDtos.WebSourceView;
import com.oneai.dal.entity.KbWebSourceEntity;
import com.oneai.dal.repo.KbDocumentRepository;
import com.oneai.dal.repo.KbWebSourceRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 网页数据源：按间隔定时抓取，内容摘要未变化时跳过重新训练，实现增量同步。
 */
@Service
public class KbWebSourceService {

    private static final Logger log = LoggerFactory.getLogger(KbWebSourceService.class);

    private final KbWebSourceRepository sourceRepository;
    private final KbDocumentRepository documentRepository;
    private final KbService kbService;

    public KbWebSourceService(KbWebSourceRepository sourceRepository,
                              KbDocumentRepository documentRepository, KbService kbService) {
        this.sourceRepository = sourceRepository;
        this.documentRepository = documentRepository;
        this.kbService = kbService;
    }

    @Transactional(readOnly = true)
    public List<WebSourceView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        return sourceRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(KbWebSourceService::toView)
                .toList();
    }

    @Transactional
    public WebSourceView create(String tenantId, String kbId, CreateWebSourceRequest request) {
        kbService.require(tenantId, kbId);
        KbWebSourceEntity entity = new KbWebSourceEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setKbId(kbId);
        entity.setUrl(request.url().strip());
        entity.setIntervalMinutes(request.intervalMinutes() == null ? 60
                : Math.max(5, Math.min(1440, request.intervalMinutes())));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(Instant.now());
        sourceRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public WebSourceView setEnabled(String tenantId, String sourceId, boolean enabled) {
        KbWebSourceEntity entity = require(tenantId, sourceId);
        entity.setEnabled(enabled);
        sourceRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String sourceId) {
        sourceRepository.delete(require(tenantId, sourceId));
    }

    /** 手动立即同步。 */
    @Transactional
    public WebSourceView syncNow(String tenantId, String sourceId) {
        KbWebSourceEntity entity = require(tenantId, sourceId);
        sync(entity);
        return toView(entity);
    }

    @Scheduled(fixedDelay = 60_000L, initialDelay = 45_000L)
    public void tick() {
        Instant now = Instant.now();
        for (KbWebSourceEntity entity : sourceRepository.findByEnabledTrue()) {
            Instant last = entity.getLastSyncAt() == null ? entity.getCreatedAt() : entity.getLastSyncAt();
            if (Duration.between(last, now).toMinutes() < entity.getIntervalMinutes()) {
                continue;
            }
            try {
                sync(entity);
            } catch (Exception ex) {
                log.warn("网页数据源同步失败 source={}", entity.getId(), ex);
            }
            sourceRepository.save(entity);
        }
    }

    private void sync(KbWebSourceEntity entity) {
        entity.setLastSyncAt(Instant.now());
        try {
            PageFetcher.Page page = PageFetcher.fetch(entity.getUrl());
            String hash = sha256(page.text());
            if (hash.equals(entity.getLastHash())) {
                entity.setLastStatus("SKIPPED");
                entity.setLastError(null);
                sourceRepository.save(entity);
                return;
            }
            if (entity.getDocumentId() != null) {
                documentRepository.findByIdAndTenantId(entity.getDocumentId(), entity.getTenantId())
                        .ifPresent(document -> {
                            try {
                                kbService.deleteDocument(entity.getTenantId(), entity.getKbId(),
                                        document.getId());
                            } catch (RuntimeException ex) {
                                log.warn("删除旧网页文档失败 document={}", document.getId(), ex);
                            }
                        });
            }
            var document = kbService.ingestText(entity.getTenantId(), null, entity.getKbId(),
                    new com.oneai.contract.kb.KbDtos.IngestTextRequest(
                            page.title(), page.text(), null, List.of("web-sync")));
            entity.setDocumentId(document.id());
            entity.setLastHash(hash);
            entity.setLastStatus("SUCCESS");
            entity.setLastError(null);
        } catch (Exception ex) {
            entity.setLastStatus("FAILED");
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            entity.setLastError(message.length() > 480 ? message.substring(0, 480) : message);
        }
        sourceRepository.save(entity);
    }

    private KbWebSourceEntity require(String tenantId, String sourceId) {
        KbWebSourceEntity entity = sourceRepository.findByIdAndTenantId(sourceId, tenantId);
        if (entity == null) {
            throw ApiException.notFound("网页数据源不存在");
        }
        return entity;
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static WebSourceView toView(KbWebSourceEntity entity) {
        return new WebSourceView(entity.getId(), entity.getKbId(), entity.getUrl(),
                entity.getIntervalMinutes(), entity.isEnabled(), entity.getLastStatus(), entity.getLastError(),
                entity.getLastSyncAt(), entity.getDocumentId(), entity.getCreatedAt());
    }
}
