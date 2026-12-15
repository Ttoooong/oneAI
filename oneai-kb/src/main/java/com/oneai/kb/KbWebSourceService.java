package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.CreateWebSourceRequest;
import com.oneai.contract.kb.KbDtos.WebSourceView;
import com.oneai.dal.entity.KbWebSourceEntity;
import com.oneai.dal.repo.KbWebSourceRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
 * 网页数据源：按周期抓取，正文哈希变化时重建同一文档，实现增量同步。
 */
@Service
public class KbWebSourceService {

    private static final Logger log = LoggerFactory.getLogger(KbWebSourceService.class);
    private static final int MIN_INTERVAL_MINUTES = 5;
    private static final int DEFAULT_INTERVAL_MINUTES = 1440;

    private final KbWebSourceRepository sourceRepository;
    private final KbService kbService;

    public KbWebSourceService(KbWebSourceRepository sourceRepository, KbService kbService) {
        this.sourceRepository = sourceRepository;
        this.kbService = kbService;
    }

    @Transactional
    public WebSourceView create(String tenantId, String kbId, CreateWebSourceRequest request) {
        kbService.require(tenantId, kbId);
        String url = request.url().strip();
        int interval = request.intervalMinutes() == null
                ? DEFAULT_INTERVAL_MINUTES
                : Math.max(MIN_INTERVAL_MINUTES, request.intervalMinutes());
        KbWebSourceEntity entity = new KbWebSourceEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setKbId(kbId);
        entity.setUrl(url);
        entity.setName(request.name() == null || request.name().isBlank() ? url : request.name().strip());
        entity.setIntervalMinutes(interval);
        entity.setEnabled(true);
        entity.setLastStatus("PENDING");
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        sourceRepository.save(entity);
        return toView(entity);
    }

    @Transactional(readOnly = true)
    public List<WebSourceView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        return sourceRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(KbWebSourceService::toView)
                .toList();
    }

    @Transactional
    public void delete(String tenantId, String kbId, String sourceId) {
        KbWebSourceEntity entity = require(tenantId, kbId, sourceId);
        sourceRepository.delete(entity);
    }

    /** 手动立即同步：抓取失败时向调用方抛出明确错误，同时记录到数据源状态。 */
    public WebSourceView syncNow(String tenantId, String kbId, String sourceId) {
        KbWebSourceEntity entity = require(tenantId, kbId, sourceId);
        try {
            return toView(sync(entity, "system"));
        } catch (RuntimeException ex) {
            throw ex instanceof ApiException apiException
                    ? apiException : ApiException.upstream("同步失败：" + ex.getMessage());
        }
    }

    /** 每 60 秒扫描一次到期数据源；首次抓取后按各自间隔执行。 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 45_000)
    public void syncDue() {
        Instant now = Instant.now();
        for (KbWebSourceEntity entity : sourceRepository.findByEnabledTrue()) {
            if (entity.getLastSyncAt() != null
                    && entity.getLastSyncAt().plusSeconds(60L * entity.getIntervalMinutes()).isAfter(now)) {
                continue;
            }
            try {
                sync(entity, "system");
            } catch (Exception ex) {
                log.warn("web source sync failed id={} url={}", entity.getId(), entity.getUrl(), ex);
            }
        }
    }

    private KbWebSourceEntity sync(KbWebSourceEntity entity, String userId) {
        try {
            PageFetcher.Page page = PageFetcher.fetch(entity.getUrl());
            String hash = sha256(page.text());
            Instant now = Instant.now();
            if (hash.equals(entity.getLastHash())) {
                entity.setLastSyncAt(now);
                entity.setLastStatus("UNCHANGED");
                entity.setLastError(null);
                entity.setUpdatedAt(now);
                sourceRepository.save(entity);
                return entity;
            }
            var document = kbService.upsertWebDocument(entity.getTenantId(), userId, entity.getKbId(),
                    entity.getName(), page.text(), entity.getDocumentId());
            entity.setDocumentId(document.id());
            entity.setName(page.title());
            entity.setLastHash(hash);
            entity.setLastSyncAt(now);
            entity.setLastStatus("SUCCESS");
            entity.setLastError(null);
            entity.setUpdatedAt(now);
            sourceRepository.save(entity);
            return entity;
        } catch (RuntimeException ex) {
            entity.setLastSyncAt(Instant.now());
            entity.setLastStatus("FAILED");
            entity.setLastError(truncate(ex.getMessage(), 1000));
            entity.setUpdatedAt(Instant.now());
            sourceRepository.save(entity);
            throw ex;
        }
    }

    private KbWebSourceEntity require(String tenantId, String kbId, String sourceId) {
        return sourceRepository.findById(sourceId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("网页数据源不存在"));
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private static WebSourceView toView(KbWebSourceEntity entity) {
        return new WebSourceView(entity.getId(), entity.getKbId(), entity.getUrl(), entity.getName(),
                entity.getIntervalMinutes(), entity.getDocumentId(), entity.getLastStatus(),
                entity.getLastError(), entity.getLastSyncAt(), entity.isEnabled(), entity.getCreatedAt());
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
