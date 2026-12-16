package com.oneai.studio;

import com.oneai.contract.studio.StudioDtos.PortalItem;
import com.oneai.contract.studio.StudioDtos.PortalView;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.repo.AppRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 门户：把工作空间内已发布的应用聚合成一个面向终端用户的入口列表。
 *
 * <p>对话应用、工作流、Agent 三种类型在门户里是平级的——用户不关心背后是哪种编排，
 * 只关心"能跟谁聊天"。因此门户只暴露展示信息（名称、描述、图标、开场白），
 * 内部配置仍留在各自的编辑页。
 */
@Service
public class PortalService {

    private final AppRepository appRepository;
    private final AppService appService;

    public PortalService(AppRepository appRepository, AppService appService) {
        this.appRepository = appRepository;
        this.appService = appService;
    }

    @Transactional(readOnly = true)
    public PortalView portal(String tenantId) {
        List<PortalItem> published = appRepository.findByTenantIdAndPublishedTrueOrderByUpdatedAtDesc(tenantId)
                .stream()
                .map(this::toItem)
                .toList();
        long draftCount = appRepository.countByTenantIdAndPublishedFalse(tenantId);
        return new PortalView(published, draftCount);
    }

    private PortalItem toItem(AppEntity entity) {
        return new PortalItem(entity.getId(), entity.getName(), entity.getType(), entity.getDescription(),
                entity.getIcon(), openingMessage(entity), entity.getUpdatedAt());
    }

    /** 开场白只有对话应用显式配置；其他类型给一句通用引导，避免卡片空着。 */
    private String openingMessage(AppEntity entity) {
        Object config = appService.readJson(entity.getConfig()).get("openingMessage");
        if (config instanceof String text && !text.isBlank()) {
            return text.strip();
        }
        return switch (entity.getType()) {
            case "WORKFLOW" -> "描述你的需求，我会按流程处理。";
            case "AGENT" -> "有问题尽管问我。";
            default -> "你好，有什么可以帮你？";
        };
    }
}
