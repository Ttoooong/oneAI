package com.oneai.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.contract.studio.StudioDtos.CreateSkillRequest;
import com.oneai.contract.studio.StudioDtos.RunSkillResponse;
import com.oneai.contract.studio.StudioDtos.SkillParam;
import com.oneai.contract.studio.StudioDtos.SkillVersionView;
import com.oneai.contract.studio.StudioDtos.SkillView;
import com.oneai.contract.studio.StudioDtos.UpdateSkillRequest;
import com.oneai.dal.entity.SkillEntity;
import com.oneai.dal.entity.SkillVersionEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.SkillRepository;
import com.oneai.dal.repo.SkillVersionRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 技能服务：可复用的提示词能力单元，支持在线试运行。
 *
 * <p>首次访问时会为租户写入一组内置技能，保证 Skills Hub 打开即有内容可用。
 */
@Service
public class SkillService {

    private final SkillRepository skillRepository;
    private final SkillVersionRepository skillVersionRepository;
    private final UsageRecordRepository usageRepository;
    private final ToolQuotaService quotaService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    public SkillService(SkillRepository skillRepository, SkillVersionRepository skillVersionRepository,
                        UsageRecordRepository usageRepository, ToolQuotaService quotaService,
                        ChatModel chatModel, ObjectMapper objectMapper) {
        this.skillRepository = skillRepository;
        this.skillVersionRepository = skillVersionRepository;
        this.usageRepository = usageRepository;
        this.quotaService = quotaService;
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public List<SkillView> list(String tenantId) {
        List<SkillEntity> entities = skillRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        if (entities.stream().noneMatch(SkillEntity::isBuiltin)) {
            seedBuiltins(tenantId);
            entities = skillRepository.findByTenantIdOrderByCreatedAtDesc(tenantId);
        }
        return entities.stream().map(this::toView).toList();
    }

    @Transactional
    public SkillView create(String tenantId, CreateSkillRequest request) {
        SkillEntity entity = new SkillEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setDescription(request.description());
        entity.setCategory(request.category() == null || request.category().isBlank()
                ? "通用" : request.category().strip());
        entity.setPrompt(request.prompt());
        entity.setParams(writeJson(request.params() == null ? List.of() : request.params()));
        entity.setEnabled(request.enabled() == null || request.enabled());
        entity.setBuiltin(false);
        entity.setUsageCount(0);
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        skillRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public SkillView update(String tenantId, String skillId, UpdateSkillRequest request) {
        SkillEntity entity = require(tenantId, skillId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().strip());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.category() != null && !request.category().isBlank()) {
            entity.setCategory(request.category().strip());
        }
        if (request.prompt() != null && !request.prompt().isBlank()) {
            entity.setPrompt(request.prompt());
        }
        if (request.params() != null) {
            entity.setParams(writeJson(request.params()));
        }
        if (request.enabled() != null) {
            entity.setEnabled(request.enabled());
        }
        entity.setUpdatedAt(Instant.now());
        skillRepository.save(entity);
        return toView(entity);
    }

    @Transactional
    public void delete(String tenantId, String skillId) {
        skillRepository.delete(require(tenantId, skillId));
    }

    /** 发布：冻结当前提示词与参数为下一个版本，执行时优先使用已发布版本。 */
    @Transactional
    public SkillVersionView publish(String tenantId, String userId, String skillId, String changelog) {
        SkillEntity skill = require(tenantId, skillId);
        int nextVersion = skillVersionRepository
                .findFirstByTenantIdAndSkillIdOrderByVersionDesc(tenantId, skillId)
                .map(version -> version.getVersion() + 1)
                .orElse(1);

        SkillVersionEntity version = new SkillVersionEntity();
        version.setId(UUID.randomUUID().toString());
        version.setTenantId(tenantId);
        version.setSkillId(skillId);
        version.setVersion(nextVersion);
        version.setPrompt(skill.getPrompt());
        version.setParams(skill.getParams());
        version.setChangelog(changelog == null || changelog.isBlank() ? null : changelog.strip());
        version.setPublishedBy(userId);
        version.setPublishedAt(Instant.now());
        skillVersionRepository.save(version);

        skill.setPublishedVersion(nextVersion);
        skill.setUpdatedAt(Instant.now());
        skillRepository.save(skill);
        return toVersionView(version);
    }

    @Transactional(readOnly = true)
    public List<SkillVersionView> versions(String tenantId, String skillId) {
        require(tenantId, skillId);
        return skillVersionRepository.findByTenantIdAndSkillIdOrderByVersionDesc(tenantId, skillId)
                .stream().map(this::toVersionView).toList();
    }

    /** 执行时使用最近发布的快照；从未发布则回退到当前草稿。 */
    private String effectivePrompt(String tenantId, SkillEntity skill) {
        if (skill.getPublishedVersion() <= 0) {
            return skill.getPrompt();
        }
        return skillVersionRepository
                .findByTenantIdAndSkillIdAndVersion(tenantId, skill.getId(), skill.getPublishedVersion())
                .map(SkillVersionEntity::getPrompt)
                .orElse(skill.getPrompt());
    }

    /** 试运行：按技能提示词执行一次，结果直接回显，并计入用量。 */
    public RunSkillResponse run(String tenantId, String userId, String skillId, String input) {
        SkillEntity skill = require(tenantId, skillId);
        if (!skill.isEnabled()) {
            throw ApiException.validation("该技能已停用");
        }
        quotaService.enforce(tenantId, "SKILL", skill.getName());
        String userInput = input == null || input.isBlank() ? "请说明你能做什么" : input;
        List<ModelMessage> messages = new ArrayList<>();
        messages.add(ModelMessage.system(effectivePrompt(tenantId, skill)));
        messages.add(ModelMessage.user(userInput));

        StringBuilder output = new StringBuilder();
        chatModel.stream(messages, output::append);
        String content = output.toString();

        int promptTokens = messages.stream().mapToInt(message -> TokenCounter.estimate(message.content())).sum();
        int completionTokens = TokenCounter.estimate(content);

        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("SKILL");
        usage.setModel(chatModel.name());
        usage.setPromptTokens(promptTokens);
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);

        skill.setUsageCount(skill.getUsageCount() + 1);
        skill.setUpdatedAt(Instant.now());
        skillRepository.save(skill);

        return new RunSkillResponse(content, promptTokens, completionTokens);
    }

    @Transactional
    public SkillEntity require(String tenantId, String skillId) {
        return skillRepository.findByIdAndTenantId(skillId, tenantId)
                .orElseThrow(() -> ApiException.notFound("技能不存在"));
    }

    private void seedBuiltins(String tenantId) {
        List<CreateSkillRequest> builtins = List.of(
                new CreateSkillRequest("文档摘要",
                        "把长文本压缩成不超过 5 句的摘要，保留关键数字与结论",
                        "文本",
                        """
                                你是一名信息提炼专家。请把用户提供的原文压缩成不超过 5 句的摘要。
                                要求：保留关键数字、时间与结论；不引入原文没有的信息；直接输出摘要正文。
                                """,
                        List.of(new SkillParam("text", "string", "需要摘要的原文", true)),
                        true),
                new CreateSkillRequest("要点提炼",
                        "把内容整理成 3-6 条可执行要点",
                        "文本",
                        """
                                请把用户提供的内容整理为 3 到 6 条要点。
                                要求：每条以 "- " 开头，不超过 40 字，覆盖原文的主要信息，不重复。
                                """,
                        List.of(new SkillParam("text", "string", "需要提炼的内容", true)),
                        true),
                new CreateSkillRequest("术语解释",
                        "面向非专业读者解释一个术语",
                        "知识",
                        """
                                请向非专业读者解释用户给出的术语。
                                结构：先一句话定义，再给一个生活化类比，最后说明一个常见误解。
                                """,
                        List.of(new SkillParam("term", "string", "需要解释的术语", true)),
                        true));

        for (int i = 0; i < builtins.size(); i++) {
            CreateSkillRequest request = builtins.get(i);
            SkillEntity entity = new SkillEntity();
            entity.setId(UUID.nameUUIDFromBytes((tenantId + ":" + request.name()).getBytes()).toString());
            entity.setTenantId(tenantId);
            entity.setName(request.name());
            entity.setDescription(request.description());
            entity.setCategory(request.category());
            entity.setPrompt(request.prompt());
            entity.setParams(writeJson(request.params()));
            entity.setEnabled(true);
            entity.setBuiltin(true);
            entity.setUsageCount(0);
            Instant now = Instant.now().plusMillis(i);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            skillRepository.save(entity);
        }
    }

    private SkillView toView(SkillEntity entity) {
        return new SkillView(entity.getId(), entity.getName(), entity.getDescription(), entity.getCategory(),
                entity.getPrompt(), readParams(entity.getParams()), entity.isEnabled(), entity.isBuiltin(),
                entity.getUsageCount(), entity.getPublishedVersion(), entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private SkillVersionView toVersionView(SkillVersionEntity entity) {
        return new SkillVersionView(entity.getId(), entity.getSkillId(), entity.getVersion(),
                entity.getPrompt(), readParams(entity.getParams()), entity.getChangelog(),
                entity.getPublishedBy(), entity.getPublishedAt());
    }

    private List<SkillParam> readParams(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<SkillParam>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "[]";
        }
    }
}
