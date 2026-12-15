package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.CreateSkillRequest;
import com.oneai.contract.studio.StudioDtos.PublishSkillRequest;
import com.oneai.contract.studio.StudioDtos.RunSkillRequest;
import com.oneai.contract.studio.StudioDtos.RunSkillResponse;
import com.oneai.contract.studio.StudioDtos.SkillVersionView;
import com.oneai.contract.studio.StudioDtos.SkillView;
import com.oneai.contract.studio.StudioDtos.UpdateSkillRequest;
import com.oneai.studio.SkillService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Skills Hub API：技能管理、版本发布与在线试运行。
 */
@RestController
@RequestMapping("/api/v1/studio/skills")
public class SkillController {

    private final SkillService skillService;
    private final AuditService auditService;

    public SkillController(SkillService skillService, AuditService auditService) {
        this.skillService = skillService;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResult<List<SkillView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), skillService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<SkillView> create(@Valid @RequestBody CreateSkillRequest request,
                                       HttpServletRequest servletRequest) {
        SkillView view = skillService.create(AuthContext.tenantId(), request);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "skill.create", "skill",
                view.id(), RequestIds.of(servletRequest), Map.of("name", view.name()));
        return ApiResult.ok(RequestIds.of(servletRequest), view);
    }

    @PutMapping("/{skillId}")
    public ApiResult<SkillView> update(@PathVariable String skillId,
                                       @Valid @RequestBody UpdateSkillRequest request,
                                       HttpServletRequest servletRequest) {
        SkillView view = skillService.update(AuthContext.tenantId(), skillId, request);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "skill.update", "skill",
                skillId, RequestIds.of(servletRequest), Map.of("name", view.name()));
        return ApiResult.ok(RequestIds.of(servletRequest), view);
    }

    @DeleteMapping("/{skillId}")
    public ApiResult<Void> delete(@PathVariable String skillId, HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        skillService.delete(AuthContext.tenantId(), skillId);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "skill.delete", "skill",
                skillId, RequestIds.of(servletRequest), Map.of());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{skillId}/publish")
    public ApiResult<SkillVersionView> publish(@PathVariable String skillId,
                                               @RequestBody(required = false) PublishSkillRequest request,
                                               HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        String changelog = request == null ? null : request.changelog();
        SkillVersionView version = skillService.publish(AuthContext.tenantId(),
                AuthContext.userId(), skillId, changelog);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "skill.publish", "skill",
                skillId, RequestIds.of(servletRequest), Map.of("version", version.version()));
        return ApiResult.ok(RequestIds.of(servletRequest), version);
    }

    @GetMapping("/{skillId}/versions")
    public ApiResult<List<SkillVersionView>> versions(@PathVariable String skillId,
                                                      HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                skillService.versions(AuthContext.tenantId(), skillId));
    }

    @PostMapping("/{skillId}/run")
    public ApiResult<RunSkillResponse> run(@PathVariable String skillId,
                                           @Valid @RequestBody(required = false) RunSkillRequest request,
                                           HttpServletRequest servletRequest) {
        String userId = AuthContext.userId() == null ? "service" : AuthContext.userId();
        String input = request == null ? null : request.input();
        return ApiResult.ok(RequestIds.of(servletRequest),
                skillService.run(AuthContext.tenantId(), userId, skillId, input));
    }
}
