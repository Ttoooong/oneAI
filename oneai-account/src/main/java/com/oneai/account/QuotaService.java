package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.contract.tenant.TenantDtos.QuotaView;
import com.oneai.contract.tenant.TenantDtos.UpdateQuotaRequest;
import com.oneai.dal.entity.TenantQuotaEntity;
import com.oneai.dal.repo.TenantQuotaRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 套餐配额与限流：月 Token、月请求数与每分钟请求数。
 *
 * <p>月用量直接基于用量记录统计，无需额外计数表；分钟级限流使用进程内滑动窗口，
 * 单实例部署足够，多实例时可替换为 Redis 实现。
 */
@Service
public class QuotaService {

    private static final long FREE_TOKENS = 100_000L;
    private static final long FREE_REQUESTS = 2_000L;
    private static final int FREE_RATE = 60;

    private final TenantQuotaRepository quotaRepository;
    private final UsageRecordRepository usageRepository;
    private final Map<String, Deque<Long>> rateWindows = new ConcurrentHashMap<>();

    public QuotaService(TenantQuotaRepository quotaRepository, UsageRecordRepository usageRepository) {
        this.quotaRepository = quotaRepository;
        this.usageRepository = usageRepository;
    }

    @Transactional
    public TenantQuotaEntity require(String tenantId) {
        return quotaRepository.findById(tenantId).orElseGet(() -> {
            TenantQuotaEntity entity = new TenantQuotaEntity();
            entity.setTenantId(tenantId);
            entity.setPlan("FREE");
            entity.setMonthlyTokens(FREE_TOKENS);
            entity.setMonthlyRequests(FREE_REQUESTS);
            entity.setRateLimitPerMinute(FREE_RATE);
            entity.setCreatedAt(Instant.now());
            return quotaRepository.save(entity);
        });
    }

    @Transactional(readOnly = true)
    public QuotaView view(String tenantId) {
        TenantQuotaEntity quota = quotaRepository.findById(tenantId).orElse(null);
        if (quota == null) {
            quota = new TenantQuotaEntity();
            quota.setTenantId(tenantId);
            quota.setPlan("FREE");
            quota.setMonthlyTokens(FREE_TOKENS);
            quota.setMonthlyRequests(FREE_REQUESTS);
            quota.setRateLimitPerMinute(FREE_RATE);
        }
        Instant monthStart = monthStart();
        long usedTokens = usageRepository.sumTokensSince(tenantId, monthStart);
        long usedRequests = usageRepository.countByTenantIdAndCreatedAtAfter(tenantId, monthStart);
        return new QuotaView(quota.getPlan(), quota.getMonthlyTokens(), quota.getMonthlyRequests(),
                quota.getRateLimitPerMinute(), usedTokens, usedRequests,
                ratio(usedTokens, quota.getMonthlyTokens()), ratio(usedRequests, quota.getMonthlyRequests()),
                monthStart);
    }

    @Transactional
    public QuotaView update(String tenantId, UpdateQuotaRequest request) {
        TenantQuotaEntity quota = require(tenantId);
        quota.setPlan(request.plan().strip().toUpperCase());
        if (request.monthlyTokens() != null) {
            quota.setMonthlyTokens(request.monthlyTokens());
        }
        if (request.monthlyRequests() != null) {
            quota.setMonthlyRequests(request.monthlyRequests());
        }
        if (request.rateLimitPerMinute() != null) {
            quota.setRateLimitPerMinute(request.rateLimitPerMinute());
        }
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);
        return view(tenantId);
    }

    /**
     * 对话前校验：月额度超限直接拒绝，分钟级窗口超限返回 429。
     */
    @Transactional
    public void checkAndAcquire(String tenantId) {
        TenantQuotaEntity quota = require(tenantId);
        Instant monthStart = monthStart();
        if (usageRepository.countByTenantIdAndCreatedAtAfter(tenantId, monthStart)
                >= quota.getMonthlyRequests()) {
            throw new ApiException(ErrorType.RATE_LIMITED, "本月请求额度已用尽，请升级套餐");
        }
        if (usageRepository.sumTokensSince(tenantId, monthStart) >= quota.getMonthlyTokens()) {
            throw new ApiException(ErrorType.RATE_LIMITED, "本月 Token 额度已用尽，请升级套餐");
        }
        Deque<Long> window = rateWindows.computeIfAbsent(tenantId, key -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        synchronized (window) {
            while (!window.isEmpty() && now - window.peekFirst() > 60_000L) {
                window.pollFirst();
            }
            if (window.size() >= quota.getRateLimitPerMinute()) {
                throw new ApiException(ErrorType.RATE_LIMITED, "请求过于频繁，请稍后再试");
            }
            window.addLast(now);
        }
    }

    /** 月初（UTC）起点，用于统计本月用量。 */
    public static Instant monthStart() {
        return YearMonth.from(LocalDate.now(ZoneOffset.UTC)).atDay(1)
                .atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    public static Instant todayStart() {
        return LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private static double ratio(long used, long limit) {
        return limit <= 0 ? 0 : Math.min(1.0, (double) used / limit);
    }
}
