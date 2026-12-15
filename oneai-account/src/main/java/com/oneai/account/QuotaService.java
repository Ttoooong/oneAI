package com.oneai.account;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.contract.tenant.TenantDtos.QuotaView;
import com.oneai.contract.tenant.TenantDtos.UpdateQuotaRequest;
import com.oneai.dal.entity.TenantQuotaEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.TenantQuotaRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户配额：月 token / 月请求数 / 每分钟请求数。
 *
 * <p>月配额基于用量记录统计；分钟级并发用进程内滑动窗口限制。
 * 超限统一抛 429，便于客户端做退避重试。
 */
@Service
public class QuotaService {

    private static final long WINDOW_SECONDS = 60;

    private final TenantQuotaRepository quotaRepository;
    private final UsageRecordRepository usageRepository;
    private final MemberGuard memberGuard;
    private final int defaultMonthlyTokens;
    private final int defaultMonthlyRequests;
    private final int defaultRpm;
    private final Map<String, Deque<Instant>> windows = new ConcurrentHashMap<>();

    public QuotaService(TenantQuotaRepository quotaRepository, UsageRecordRepository usageRepository,
                        MemberGuard memberGuard,
                        @Value("${oneai.quota.monthly-tokens:2000000}") int defaultMonthlyTokens,
                        @Value("${oneai.quota.monthly-requests:50000}") int defaultMonthlyRequests,
                        @Value("${oneai.quota.rpm:120}") int defaultRpm) {
        this.quotaRepository = quotaRepository;
        this.usageRepository = usageRepository;
        this.memberGuard = memberGuard;
        this.defaultMonthlyTokens = defaultMonthlyTokens;
        this.defaultMonthlyRequests = defaultMonthlyRequests;
        this.defaultRpm = defaultRpm;
    }

    /** 请求入口的统一校验：超限直接拒绝，不再调用模型。 */
    public void check(String tenantId) {
        QuotaView quota = snapshot(tenantId);
        if (quota.usedTokens() >= quota.monthlyTokens()) {
            throw new ApiException(ErrorType.RATE_LIMITED,
                    "本月 token 配额已用尽（" + quota.monthlyTokens() + "），请联系管理员调整套餐");
        }
        if (quota.usedRequests() >= quota.monthlyRequests()) {
            throw new ApiException(ErrorType.RATE_LIMITED,
                    "本月请求数配额已用尽（" + quota.monthlyRequests() + "），请联系管理员调整套餐");
        }
        Deque<Instant> window = windows.computeIfAbsent(tenantId, key -> new ArrayDeque<>());
        synchronized (window) {
            Instant threshold = Instant.now().minusSeconds(WINDOW_SECONDS);
            while (!window.isEmpty() && window.peekFirst().isBefore(threshold)) {
                window.pollFirst();
            }
            if (window.size() >= quota.rpm()) {
                throw new ApiException(ErrorType.RATE_LIMITED,
                        "请求过于频繁，请在 " + WINDOW_SECONDS + " 秒内控制在 " + quota.rpm() + " 次以内");
            }
            window.addLast(Instant.now());
        }
    }

    @Transactional(readOnly = true)
    public QuotaView snapshot(String tenantId) {
        TenantQuotaEntity entity = quotaRepository.findById(tenantId).orElse(null);
        int monthlyTokens = entity == null ? defaultMonthlyTokens : entity.getMonthlyTokens();
        int monthlyRequests = entity == null ? defaultMonthlyRequests : entity.getMonthlyRequests();
        int rpm = entity == null ? defaultRpm : entity.getRpm();

        Instant monthStart = ZonedDateTime.now(ZoneOffset.UTC)
                .withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toInstant();
        List<UsageRecordEntity> records =
                usageRepository.findByTenantIdAndCreatedAtAfterOrderByCreatedAtDesc(tenantId, monthStart);
        long tokens = 0;
        for (UsageRecordEntity record : records) {
            tokens += (long) record.getPromptTokens() + record.getCompletionTokens();
        }
        Deque<Instant> window = windows.get(tenantId);
        int usedRpm = 0;
        if (window != null) {
            synchronized (window) {
                Instant threshold = Instant.now().minusSeconds(WINDOW_SECONDS);
                while (!window.isEmpty() && window.peekFirst().isBefore(threshold)) {
                    window.pollFirst();
                }
                usedRpm = window.size();
            }
        }
        return new QuotaView(monthlyTokens, tokens, monthlyRequests, records.size(), rpm, usedRpm, 1);
    }

    @Transactional
    public QuotaView update(String tenantId, String userId, UpdateQuotaRequest request) {
        memberGuard.requireAdmin(tenantId, userId);
        TenantQuotaEntity entity = quotaRepository.findById(tenantId).orElseGet(() -> {
            TenantQuotaEntity created = new TenantQuotaEntity();
            created.setTenantId(tenantId);
            created.setMonthlyTokens(defaultMonthlyTokens);
            created.setMonthlyRequests(defaultMonthlyRequests);
            created.setRpm(defaultRpm);
            created.setCreatedAt(Instant.now());
            return created;
        });
        if (request.monthlyTokens() != null) {
            if (request.monthlyTokens() <= 0) {
                throw ApiException.validation("月 token 配额必须大于 0");
            }
            entity.setMonthlyTokens(request.monthlyTokens());
        }
        if (request.monthlyRequests() != null) {
            if (request.monthlyRequests() <= 0) {
                throw ApiException.validation("月请求配额必须大于 0");
            }
            entity.setMonthlyRequests(request.monthlyRequests());
        }
        if (request.rpm() != null) {
            if (request.rpm() <= 0) {
                throw ApiException.validation("每分钟请求上限必须大于 0");
            }
            entity.setRpm(request.rpm());
        }
        entity.setUpdatedAt(Instant.now());
        quotaRepository.save(entity);
        return snapshot(tenantId);
    }
}
