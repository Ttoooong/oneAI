package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.TrainingJobView;
import com.oneai.dal.entity.KbDocumentEntity;
import com.oneai.dal.entity.KbTrainingJobEntity;
import com.oneai.dal.repo.KbDocumentRepository;
import com.oneai.dal.repo.KbTrainingJobRepository;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 知识库训练队列：把耗时的解析、分块与向量化放到后台线程执行。
 *
 * <p>任务状态落库，前端可按知识库轮询进度；失败原因同时写入文档与任务，便于排查。
 */
@Service
public class TrainingQueue {

    private static final Logger log = LoggerFactory.getLogger(TrainingQueue.class);

    private final KbTrainingJobRepository jobRepository;
    private final KbDocumentRepository documentRepository;
    private final KbService kbService;
    private final ExecutorService executor;

    public TrainingQueue(KbTrainingJobRepository jobRepository, KbDocumentRepository documentRepository,
                         KbService kbService) {
        this.jobRepository = jobRepository;
        this.documentRepository = documentRepository;
        this.kbService = kbService;
        AtomicInteger counter = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "kb-training-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    public TrainingJobView enqueue(String tenantId, String userId, String kbId, String documentId) {
        kbService.require(tenantId, kbId);
        KbDocumentEntity document = documentRepository.findByIdAndTenantId(documentId, tenantId)
                .filter(item -> item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("文档不存在"));
        if (document.getRawContent() == null || document.getRawContent().isBlank()) {
            throw ApiException.validation("该文档没有保存原文，无法重新训练，请重新上传");
        }
        document.setStatus("PROCESSING");
        document.setErrorMessage(null);
        documentRepository.save(document);

        KbTrainingJobEntity job = new KbTrainingJobEntity();
        job.setId(UUID.randomUUID().toString());
        job.setTenantId(tenantId);
        job.setKbId(kbId);
        job.setDocumentId(documentId);
        job.setStatus("QUEUED");
        job.setProgress(0);
        job.setMessage("等待执行");
        job.setAttempts(1);
        job.setCreatedAt(Instant.now());
        jobRepository.save(job);

        executor.execute(() -> process(job.getId(), tenantId, userId, kbId, documentId));
        return toView(job);
    }

    public List<TrainingJobView> list(String tenantId, String kbId) {
        kbService.require(tenantId, kbId);
        return jobRepository.findTop50ByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(TrainingQueue::toView)
                .toList();
    }

    private void process(String jobId, String tenantId, String userId, String kbId, String documentId) {
        KbTrainingJobEntity job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return;
        }
        job.setStatus("RUNNING");
        job.setProgress(10);
        job.setMessage("解析与向量化中");
        job.setStartedAt(Instant.now());
        jobRepository.save(job);

        try {
            kbService.retrain(tenantId, userId, kbId, documentId);
            job.setStatus("SUCCESS");
            job.setProgress(100);
            job.setMessage("训练完成");
        } catch (Exception ex) {
            job.setStatus("FAILED");
            job.setProgress(100);
            job.setMessage(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
            log.warn("kb training job failed job={} document={}", jobId, documentId, ex);
        } finally {
            job.setFinishedAt(Instant.now());
            jobRepository.save(job);
        }
    }

    private static TrainingJobView toView(KbTrainingJobEntity job) {
        return new TrainingJobView(job.getId(), job.getKbId(), job.getDocumentId(), job.getStatus(),
                job.getProgress(), job.getMessage(), job.getAttempts(), job.getCreatedAt(),
                job.getStartedAt(), job.getFinishedAt());
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
