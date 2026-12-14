package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.studio.StudioDtos.CreateSkillRequest;
import com.oneai.contract.studio.StudioDtos.RunSkillRequest;
import com.oneai.contract.studio.StudioDtos.RunSkillResponse;
import com.oneai.contract.studio.StudioDtos.SkillView;
import com.oneai.contract.studio.StudioDtos.UpdateSkillRequest;
import com.oneai.studio.SkillService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Skills Hub API：技能管理与在线试运行。
 */
@RestController
@RequestMapping("/api/v1/studio/skills")
public class SkillController {

    private final SkillService skillService;

    public SkillController(SkillService skillService) {
        this.skillService = skillService;
    }

    @GetMapping
    public ApiResult<List<SkillView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), skillService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<SkillView> create(@Valid @RequestBody CreateSkillRequest request,
                                       HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                skillService.create(AuthContext.tenantId(), request));
    }

    @PutMapping("/{skillId}")
    public ApiResult<SkillView> update(@PathVariable String skillId,
                                       @Valid @RequestBody UpdateSkillRequest request,
                                       HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                skillService.update(AuthContext.tenantId(), skillId, request));
    }

    @DeleteMapping("/{skillId}")
    public ApiResult<Void> delete(@PathVariable String skillId, HttpServletRequest servletRequest) {
        skillService.delete(AuthContext.tenantId(), skillId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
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
