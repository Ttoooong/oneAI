package com.oneai.studio;

import com.oneai.ai.agent.AgentResult;
import com.oneai.ai.agent.AgentStep;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.AgentRunDetailView;
import com.oneai.contract.studio.StudioDtos.AgentRunSummaryView;
import com.oneai.contract.studio.StudioDtos.AgentStepView;
import com.oneai.dal.entity.AgentRunEntity;
import com.oneai.dal.entity.AgentStepEntity;
import com.oneai.dal.repo.AgentRunRepository;
import com.oneai.dal.repo.AgentStepRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agent 运行记录：一次运行一条 run，每个决策/工具调用一条 step。
 *
 * <p>运行失败也会落库（status=FAILED + error），这样"模型超时/工具炸了"的现场可以回放，
 * 而不是只留下一条日志。
 */
@Service
public class AgentRunService {

    private final AgentRunRepository runRepository;
    private final AgentStepRepository stepRepository;

    public AgentRunService(AgentRunRepository runRepository, AgentStepRepository stepRepository) {
        this.runRepository = runRepository;
        this.stepRepository = stepRepository;
    }

    @Transactional
    public String saveSuccess(String tenantId, String userId, String appId, String input,
                              AgentResult result, long durationMs) {
        String runId = UUID.randomUUID().toString();
        AgentRunEntity run = baseRun(runId, tenantId, userId, appId);
        run.setStatus("SUCCESS");
        run.setInput(input);
        run.setOutput(result.output());
        run.setPromptTokens(result.promptTokens());
        run.setCompletionTokens(result.completionTokens());
        run.setStepCount(result.steps().size());
        run.setDurationMs(durationMs);
        runRepository.save(run);
        saveSteps(tenantId, runId, result.steps());
        return runId;
    }

    @Transactional
    public String saveFailure(String tenantId, String userId, String appId, String input,
                              String error, List<AgentStep> steps, long durationMs) {
        String runId = UUID.randomUUID().toString();
        AgentRunEntity run = baseRun(runId, tenantId, userId, appId);
        run.setStatus("FAILED");
        run.setInput(input);
        run.setOutput("");
        run.setError(error);
        run.setStepCount(steps.size());
        run.setDurationMs(durationMs);
        runRepository.save(run);
        saveSteps(tenantId, runId, steps);
        return runId;
    }

    @Transactional(readOnly = true)
    public List<AgentRunSummaryView> list(String tenantId, String appId) {
        return runRepository.findByTenantIdAndAppIdOrderByCreatedAtDesc(tenantId, appId).stream()
                .map(AgentRunService::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public AgentRunDetailView detail(String tenantId, String runId) {
        AgentRunEntity run = runRepository.findByTenantIdAndId(tenantId, runId)
                .orElseThrow(() -> ApiException.notFound("运行记录不存在"));
        List<AgentStepView> steps = stepRepository
                .findByTenantIdAndRunIdOrderBySeqAsc(tenantId, runId).stream()
                .map(AgentRunService::toView)
                .toList();
        return new AgentRunDetailView(toView(run), steps);
    }

    private void saveSteps(String tenantId, String runId, List<AgentStep> steps) {
        Instant now = Instant.now();
        List<AgentStepEntity> entities = steps.stream().map(step -> {
            AgentStepEntity entity = new AgentStepEntity();
            entity.setId(UUID.randomUUID().toString());
            entity.setRunId(runId);
            entity.setTenantId(tenantId);
            entity.setSeq(step.seq());
            entity.setType(step.type());
            entity.setThought(step.thought());
            entity.setToolName(step.toolName());
            entity.setArguments(step.arguments());
            entity.setResult(step.result());
            entity.setLatencyMs(step.latencyMs());
            entity.setOk(step.ok());
            entity.setCreatedAt(now);
            return entity;
        }).toList();
        stepRepository.saveAll(entities);
    }

    private static AgentRunEntity baseRun(String id, String tenantId, String userId, String appId) {
        AgentRunEntity run = new AgentRunEntity();
        run.setId(id);
        run.setTenantId(tenantId);
        run.setUserId(userId);
        run.setAppId(appId);
        run.setCreatedAt(Instant.now());
        return run;
    }

    private static AgentRunSummaryView toView(AgentRunEntity run) {
        return new AgentRunSummaryView(run.getId(), run.getAppId(), run.getStatus(), run.getInput(),
                run.getOutput(), run.getStepCount(), run.getPromptTokens(), run.getCompletionTokens(),
                run.getDurationMs(), run.getError(), run.getCreatedAt());
    }

    private static AgentStepView toView(AgentStepEntity entity) {
        return new AgentStepView(entity.getSeq(), entity.getType(), entity.getToolName(),
                entity.getArguments(), entity.getResult(), entity.getLatencyMs(), entity.isOk());
    }
}
