package com.oneai.studio;

import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.WorkflowVersionView;
import com.oneai.dal.entity.AppEntity;
import com.oneai.dal.entity.WorkflowVersionEntity;
import com.oneai.dal.repo.WorkflowVersionRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作流版本：发布快照、版本列表与回滚。
 *
 * <p>每次发布保存完整画布；回滚前先为当前画布自动打一个快照，避免误操作丢失改动。
 */
@Service
public class WorkflowVersionService {

    private final WorkflowVersionRepository versionRepository;
    private final AppService appService;

    public WorkflowVersionService(WorkflowVersionRepository versionRepository, AppService appService) {
        this.versionRepository = versionRepository;
        this.appService = appService;
    }

    @Transactional(readOnly = true)
    public List<WorkflowVersionView> list(String tenantId, String appId) {
        requireWorkflow(tenantId, appId);
        return versionRepository.findByTenantIdAndAppIdOrderByVersionDesc(tenantId, appId).stream()
                .map(WorkflowVersionService::toView)
                .toList();
    }

    @Transactional
    public WorkflowVersionView publish(String tenantId, String userId, String appId, String note) {
        AppEntity app = requireWorkflow(tenantId, appId);
        WorkflowVersionEntity version = snapshot(tenantId, userId, app,
                note == null || note.isBlank() ? "发布版本" : note.strip());
        app.setPublished(true);
        app.setUpdatedAt(Instant.now());
        return toView(version);
    }

    @Transactional
    public com.oneai.contract.studio.StudioDtos.AppView restore(String tenantId, String userId, String appId,
                                                                String versionId) {
        AppEntity app = requireWorkflow(tenantId, appId);
        WorkflowVersionEntity target = versionRepository.findByIdAndTenantIdAndAppId(versionId, tenantId, appId)
                .orElseThrow(() -> ApiException.notFound("工作流版本不存在"));
        snapshot(tenantId, userId, app, "回滚到 v" + target.getVersion() + " 前的自动备份");
        app.setConfig(target.getConfig());
        app.setPublished(true);
        app.setUpdatedAt(Instant.now());
        return appService.toView(app);
    }

    private WorkflowVersionEntity snapshot(String tenantId, String userId, AppEntity app, String note) {
        int next = versionRepository.findFirstByTenantIdAndAppIdOrderByVersionDesc(tenantId, app.getId())
                .map(version -> version.getVersion() + 1)
                .orElse(1);
        WorkflowVersionEntity version = new WorkflowVersionEntity();
        version.setId(UUID.randomUUID().toString());
        version.setTenantId(tenantId);
        version.setAppId(app.getId());
        version.setVersion(next);
        version.setNote(note);
        version.setConfig(app.getConfig());
        version.setCreatedBy(userId);
        version.setCreatedAt(Instant.now());
        versionRepository.save(version);
        return version;
    }

    private AppEntity requireWorkflow(String tenantId, String appId) {
        AppEntity app = appService.require(tenantId, appId);
        if (!"WORKFLOW".equals(app.getType())) {
            throw ApiException.validation("该应用不是工作流类型");
        }
        return app;
    }

    private static WorkflowVersionView toView(WorkflowVersionEntity version) {
        return new WorkflowVersionView(version.getId(), version.getAppId(), version.getVersion(),
                version.getNote(), version.getCreatedBy(), version.getCreatedAt());
    }
}
