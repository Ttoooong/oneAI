package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.contract.studio.StudioDtos.CreateQuotaPolicyRequest;
import com.oneai.contract.studio.StudioDtos.QuotaPolicyView;
import com.oneai.dal.entity.QuotaPolicyEntity;
import com.oneai.dal.repo.QuotaPolicyRepository;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工具级配额：按 TOOL / SKILL 维度限制每分钟调用次数。
 *
 * <p>单机滑动窗口，超限抛 429 语义；未配置策略时不限制，保证默认可用。
 */
@Service
public class ToolQuotaService {

    private static final long WINDOW_NANOS = TimeUnit.MINUTES.toNanos(1);
    private static final String WILDCARD = "*";

    private final QuotaPolicyRepository repository;
    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    public ToolQuotaService(QuotaPolicyRepository repository) {
        this.repository = repository;
    }

    /** 调用前检查；超限抛出 RATE_LIMITED。 */
    public void enforce(String tenantId, String scope, String target) {
        int limit = resolveLimit(tenantId, scope, target);
        if (limit <= 0) {
            return;
        }
        String key = tenantId + "|" + scope + "|" + target;
        Deque<Long> queue = hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (queue) {
            long now = System.nanoTime();
            while (!queue.isEmpty() && now - queue.peekFirst() > WINDOW_NANOS) {
                queue.removeFirst();
            }
            if (queue.size() >= limit) {
                throw new ApiException(ErrorType.RATE_LIMITED,
                        "调用超出配额：" + target + " 每分钟最多 " + limit + " 次");
            }
            queue.addLast(now);
        }
    }

    /**
     * 清理窗口期已过的记录。
     *
     * <p>{@link #hits} 的键来自请求里的工具名，若不清理，攻击者用大量不同的
     * 工具名就能让这张表无限增长。这里定期把超过一个窗口期的键删掉。
     */
    @Scheduled(fixedDelay = 120_000L, initialDelay = 120_000L)
    public void evictExpired() {
        long now = System.nanoTime();
        hits.entrySet().removeIf(entry -> {
            Deque<Long> queue = entry.getValue();
            synchronized (queue) {
                while (!queue.isEmpty() && now - queue.peekFirst() > WINDOW_NANOS) {
                    queue.removeFirst();
                }
                return queue.isEmpty();
            }
        });
    }

    @Transactional(readOnly = true)
    public List<QuotaPolicyView> list(String tenantId) {
        return repository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .map(this::toView).toList();
    }

    @Transactional
    public QuotaPolicyView create(String tenantId, CreateQuotaPolicyRequest request) {
        String scope = request.scope() == null ? "" : request.scope().trim().toUpperCase();
        if (!List.of("TOOL", "SKILL").contains(scope)) {
            throw ApiException.validation("配额维度仅支持 TOOL / SKILL");
        }
        if (request.limitPerMinute() == null || request.limitPerMinute() <= 0) {
            throw ApiException.validation("每分钟配额必须大于 0");
        }
        QuotaPolicyEntity entity = new QuotaPolicyEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setScope(scope);
        entity.setTarget(request.target().trim());
        entity.setLimitPerMinute(request.limitPerMinute());
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setCreatedAt(Instant.now());
        return toView(repository.save(entity));
    }

    @Transactional
    public void delete(String tenantId, String policyId) {
        QuotaPolicyEntity entity = repository.findByIdAndTenantId(policyId, tenantId)
                .orElseThrow(() -> ApiException.notFound("配额策略不存在"));
        repository.delete(entity);
    }

    private int resolveLimit(String tenantId, String scope, String target) {
        int limit = 0;
        for (QuotaPolicyEntity policy : repository.findByTenantIdAndEnabledTrue(tenantId)) {
            if (!scope.equalsIgnoreCase(policy.getScope())) {
                continue;
            }
            if (!WILDCARD.equals(policy.getTarget()) && !policy.getTarget().equals(target)) {
                continue;
            }
            if (limit == 0 || policy.getLimitPerMinute() < limit) {
                limit = policy.getLimitPerMinute();
            }
        }
        return limit;
    }

    private QuotaPolicyView toView(QuotaPolicyEntity entity) {
        return new QuotaPolicyView(entity.getId(), entity.getScope(), entity.getTarget(),
                entity.getLimitPerMinute(), entity.isEnabled(), entity.getCreatedAt());
    }
}
