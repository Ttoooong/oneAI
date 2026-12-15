package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.common.error.ErrorType;
import com.oneai.common.text.SecretHash;
import com.oneai.contract.studio.StudioDtos.AppShareView;
import com.oneai.contract.studio.StudioDtos.CreateAppShareRequest;
import com.oneai.contract.studio.StudioDtos.PublicShareView;
import com.oneai.contract.studio.StudioDtos.UpdateAppShareRequest;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.AppShareEntity;
import com.oneai.dal.repo.AppShareRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用发布与分享：管理端创建/停用分享，公开端按 token 访问应用。
 *
 * <p>分享只是「允许匿名访问某一个应用」的凭证，不复制应用配置；
 * 应用配置变更后分享立即生效，避免出现分享内容与当前应用不一致。
 */
@Service
public class ShareService {

    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int TOKEN_LENGTH = 32;
    private static final int RATE_LIMIT_PER_MINUTE = 60;
    private static final long RATE_WINDOW_MILLIS = 60_000L;

    private final AppShareRepository shareRepository;
    private final AppService appService;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, RateWindow> rateWindows = new ConcurrentHashMap<>();

    public ShareService(AppShareRepository shareRepository, AppService appService) {
        this.shareRepository = shareRepository;
        this.appService = appService;
    }

    /** 已通过校验的分享上下文。 */
    public record Resolved(AppShareEntity share, AppEntity app, Map<String, Object> config) {
    }

    @Transactional(readOnly = true)
    public List<AppShareView> list(String tenantId, String appId) {
        appService.require(tenantId, appId);
        return shareRepository.findByTenantIdAndAppIdOrderByCreatedAtDesc(tenantId, appId).stream()
                .map(ShareService::toView)
                .toList();
    }

    @Transactional
    public AppShareView create(String tenantId, String userId, String appId, CreateAppShareRequest request) {
        AppEntity app = appService.require(tenantId, appId);
        AppShareEntity share = new AppShareEntity();
        share.setId(UUID.randomUUID().toString());
        share.setTenantId(tenantId);
        share.setAppId(app.getId());
        share.setToken(randomToken());
        share.setName(request == null || request.name() == null || request.name().isBlank()
                ? app.getName() + " 分享链接" : request.name().strip());
        share.setEnabled(true);
        if (request != null && request.password() != null && !request.password().isBlank()) {
            share.setPasswordHash(SecretHash.hash(request.password()));
        }
        share.setExpiresAt(request == null ? null : request.expiresAt());
        share.setAccessCount(0);
        share.setCreatedBy(userId);
        share.setCreatedAt(Instant.now());
        shareRepository.save(share);
        return toView(share);
    }

    @Transactional
    public AppShareView update(String tenantId, String appId, String shareId, UpdateAppShareRequest request) {
        AppShareEntity share = require(tenantId, appId, shareId);
        if (request.name() != null && !request.name().isBlank()) {
            share.setName(request.name().strip());
        }
        if (request.enabled() != null) {
            share.setEnabled(request.enabled());
        }
        if (request.password() != null) {
            // 传空字符串表示取消访问密码
            share.setPasswordHash(request.password().isBlank() ? null : SecretHash.hash(request.password()));
        }
        if (request.expiresAt() != null) {
            share.setExpiresAt(request.expiresAt());
        }
        shareRepository.save(share);
        return toView(share);
    }

    @Transactional
    public void delete(String tenantId, String appId, String shareId) {
        shareRepository.delete(require(tenantId, appId, shareId));
    }

    @Transactional(readOnly = true)
    public PublicShareView publicView(String token) {
        Resolved resolved = resolve(token, null, false);
        Map<String, Object> config = resolved.config();
        String opening = config.get("openingMessage") instanceof String message ? message : null;
        AppEntity app = resolved.app();
        return new PublicShareView(app.getName(), app.getType(), app.getIcon(), app.getDescription(),
                opening, resolved.share().getPasswordHash() != null);
    }

    /**
     * 校验分享链接。{@code verifyPassword=false} 只用于读取公开元信息，
     * 真正对话与运行时必须校验密码。
     */
    @Transactional
    public Resolved resolve(String token, String password, boolean verifyPassword) {
        if (token == null || token.isBlank()) {
            throw ApiException.notFound("分享链接不存在");
        }
        AppShareEntity share = shareRepository.findByToken(token)
                .orElseThrow(() -> ApiException.notFound("分享链接不存在"));
        if (!share.isEnabled() || (share.getExpiresAt() != null && share.getExpiresAt().isBefore(Instant.now()))) {
            throw ApiException.notFound("分享链接已停用或已过期");
        }
        if (verifyPassword && share.getPasswordHash() != null
                && !SecretHash.matches(password, share.getPasswordHash())) {
            throw new ApiException(ErrorType.UNAUTHORIZED, "访问密码错误");
        }
        AppEntity app = appService.require(share.getTenantId(), share.getAppId());
        return new Resolved(share, app, appService.readJson(app.getConfig()));
    }

    /** 公开接口按 token 限流，避免分享链接被批量刷用。 */
    public void checkRate(String token) {
        long now = System.currentTimeMillis();
        RateWindow window = rateWindows.computeIfAbsent(token, key -> new RateWindow(now));
        synchronized (window) {
            if (now - window.start >= RATE_WINDOW_MILLIS) {
                window.start = now;
                window.count = 0;
            }
            if (++window.count > RATE_LIMIT_PER_MINUTE) {
                throw new ApiException(ErrorType.RATE_LIMITED, "访问过于频繁，请稍后再试");
            }
        }
    }

    @Transactional
    public void recordAccess(String shareId) {
        shareRepository.findById(shareId).ifPresent(share -> {
            share.setAccessCount(share.getAccessCount() + 1);
            share.setLastAccessAt(Instant.now());
            shareRepository.save(share);
        });
    }

    /** 分享链接的公开路径，前端与嵌入脚本共用。 */
    public static String publicPath(String token) {
        return "/share/" + token;
    }

    private AppShareEntity require(String tenantId, String appId, String shareId) {
        return shareRepository.findByIdAndTenantIdAndAppId(shareId, tenantId, appId)
                .orElseThrow(() -> ApiException.notFound("分享链接不存在"));
    }

    private String randomToken() {
        StringBuilder sb = new StringBuilder(TOKEN_LENGTH);
        for (int i = 0; i < TOKEN_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    private static AppShareView toView(AppShareEntity share) {
        return new AppShareView(share.getId(), share.getAppId(), share.getName(), share.getToken(),
                share.isEnabled(), share.getPasswordHash() != null, share.getExpiresAt(),
                share.getAccessCount(), share.getLastAccessAt(), share.getCreatedAt());
    }

    private static final class RateWindow {
        private long start;
        private int count;

        private RateWindow(long start) {
            this.start = start;
        }
    }
}
