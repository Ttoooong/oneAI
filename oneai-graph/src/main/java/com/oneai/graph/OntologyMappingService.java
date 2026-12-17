package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.CreateMappingRequest;
import com.oneai.contract.graph.GraphDtos.MappingDto;
import com.oneai.contract.graph.GraphDtos.RunMappingRequest;
import com.oneai.contract.graph.GraphDtos.RunMappingResponse;
import com.oneai.dal.entity.KbChunkEntity;
import com.oneai.dal.entity.OntologyMappingEntity;
import com.oneai.dal.entity.OntologyTypeEntity;
import com.oneai.dal.repo.KbChunkRepository;
import com.oneai.dal.repo.OntologyInstanceRepository;
import com.oneai.dal.repo.OntologyMappingRepository;
import com.oneai.dal.repo.OntologyTypeRepository;
import com.oneai.graph.model.TypeDefinition;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 声明式映射：把知识库文本或直接投喂的文本，用模型抽取成对象实例与关系。
 *
 * <p>这是「知识库 → 本体」灌数据的主通道。抽取只认已定义的类型，
 * 模型输出的类型名不在本体里时直接丢弃，避免把脏数据写进图谱。</p>
 */
@Service
public class OntologyMappingService {

    private static final Logger log = LoggerFactory.getLogger(OntologyMappingService.class);

    private static final int MAX_TEXT_CHARS = 8000;
    private static final int MAX_TYPES_IN_PROMPT = 40;
    private static final int DEFAULT_MAX_CHUNKS = 20;

    private final OntologyMappingRepository mappingRepository;
    private final OntologyTypeRepository typeRepository;
    private final OntologyInstanceRepository instanceRepository;
    private final KbChunkRepository chunkRepository;
    private final OntologyInstanceService instanceService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    public OntologyMappingService(OntologyMappingRepository mappingRepository,
                                  OntologyTypeRepository typeRepository,
                                  OntologyInstanceRepository instanceRepository,
                                  KbChunkRepository chunkRepository,
                                  OntologyInstanceService instanceService,
                                  ChatModel chatModel,
                                  ObjectMapper objectMapper) {
        this.mappingRepository = mappingRepository;
        this.typeRepository = typeRepository;
        this.instanceRepository = instanceRepository;
        this.chunkRepository = chunkRepository;
        this.instanceService = instanceService;
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    public List<MappingDto> list(String tenantId, String spaceId) {
        Map<String, OntologyTypeEntity> types = typeIndex(tenantId, spaceId);
        return mappingRepository.findByTenantIdAndSpaceIdOrderByCreatedAtDesc(tenantId, spaceId)
                .stream()
                .map(entity -> toDto(entity, types))
                .toList();
    }

    @Transactional
    public MappingDto create(String tenantId, String spaceId, CreateMappingRequest request) {
        OntologyMappingEntity entity = new OntologyMappingEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setSpaceId(spaceId);
        entity.setName(request.name().trim());
        entity.setSourceKind(request.sourceKind().trim().toUpperCase());
        entity.setSourceRef(request.sourceRef());
        entity.setTargetTypeId(request.targetTypeId());
        entity.setRulesJson(writeJson(request.rules() == null ? Map.of() : request.rules()));
        entity.setStatus("IDLE");
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(entity.getCreatedAt());
        return toDto(mappingRepository.save(entity), typeIndex(tenantId, spaceId));
    }

    @Transactional
    public void delete(String tenantId, String mappingId) {
        OntologyMappingEntity entity = mappingRepository.findByIdAndTenantId(mappingId, tenantId)
                .orElseThrow(() -> ApiException.notFound("映射不存在"));
        mappingRepository.delete(entity);
    }

    public OntologyMappingEntity require(String tenantId, String mappingId) {
        return mappingRepository.findByIdAndTenantId(mappingId, tenantId)
                .orElseThrow(() -> ApiException.notFound("映射不存在"));
    }

    /**
     * 执行一次抽取。不加事务：模型调用耗时长，且希望部分成功的结果能落地。
     */
    public RunMappingResponse run(String tenantId, String spaceId, String mappingId,
                                  RunMappingRequest request) {
        OntologyMappingEntity mapping = mappingRepository.findByIdAndTenantId(mappingId, tenantId)
                .orElseThrow(() -> ApiException.notFound("映射不存在"));

        String text = resolveText(tenantId, mapping, request);
        if (text == null || text.isBlank()) {
            throw ApiException.validation("没有可抽取的文本：请提供 text 或确认知识库已有分块");
        }

        List<OntologyTypeEntity> types = typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId);
        if (types.isEmpty()) {
            throw ApiException.validation("本体里还没有任何类型，请先定义对象类型与关系类型");
        }

        mapping.setStatus("RUNNING");
        mapping.setLastRunAt(Instant.now());
        mappingRepository.save(mapping);

        // 分阶段抽取：先定实体与类型，再在实体之间抽关系。
        // 一次性让模型吐 {"objects":[],"relations":[]} 时，关系行经常引用不存在的实体名，
        // 拆分后第二阶段只允许在已识别实体间连边，脏数据显著减少。
        List<Map<String, Object>> objects;
        List<Map<String, Object>> relations;
        try {
            objects = extractObjects(text, types);
            relations = extractRelations(text, types, objects);
        } catch (ApiException e) {
            mapStatus(mapping, "FAILED", e.getMessage());
            throw e;
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("objects", objects);
        payload.put("relations", relations);

        Map<String, OntologyTypeEntity> objectTypes = new LinkedHashMap<>();
        Map<String, OntologyTypeEntity> relationTypes = new LinkedHashMap<>();
        for (OntologyTypeEntity type : types) {
            if (OntologyTypeService.KIND_OBJECT.equals(type.getKind())) {
                objectTypes.put(type.getApiName(), type);
            } else if (OntologyTypeService.KIND_RELATION.equals(type.getKind())) {
                relationTypes.put(type.getApiName(), type);
            }
        }

        int createdObjects = 0;
        int skipped = 0;
        // 实体名 -> 实例 ID，供关系行连接
        Map<String, String> resolved = new HashMap<>();

        for (Map<String, Object> item : asMapList(payload.get("objects"))) {
            String typeName = asString(item.get("type"));
            String name = asString(item.get("name"));
            OntologyTypeEntity type = objectTypes.get(typeName);
            if (type == null || name == null || name.isBlank()) {
                skipped++;
                continue;
            }
            String businessKey = name.trim();
            var existing = instanceRepository.findByTenantIdAndSpaceIdAndTypeIdAndBusinessKey(
                    tenantId, spaceId, type.getId(), businessKey);
            if (existing.isPresent()) {
                resolved.put(businessKey, existing.get().getId());
                skipped++;
                continue;
            }
            Map<String, Object> properties = asMap(item.get("properties"));
            try {
                var created = instanceService.createInstance(tenantId, spaceId,
                        new CreateInstanceRequest(type.getId(), businessKey, businessKey, properties), null);
                resolved.put(businessKey, created.id());
                createdObjects++;
            } catch (ApiException e) {
                // 必填属性缺失等校验失败，跳过该实体而不是中断整批
                skipped++;
            }
        }

        int createdRelations = 0;
        for (Map<String, Object> item : asMapList(payload.get("relations"))) {
            String typeName = asString(item.get("type"));
            String fromName = asString(item.get("from"));
            String toName = asString(item.get("to"));
            OntologyTypeEntity relation = relationTypes.get(typeName);
            String fromId = resolved.get(fromName);
            String toId = resolved.get(toName);
            if (relation == null || fromId == null || toId == null) {
                skipped++;
                continue;
            }
            try {
                instanceService.createEdge(tenantId, spaceId,
                        new CreateEdgeRequest(relation.getId(), fromId, toId, Map.of()), null);
                createdRelations++;
            } catch (ApiException e) {
                skipped++;
            }
        }

        String summary = "新建对象 " + createdObjects + " 个、关系 " + createdRelations
                + " 条，跳过 " + skipped + " 项";
        mapStatus(mapping, "DONE", summary);
        log.info("本体抽取完成 tenant={} space={} mapping={} {}", tenantId, spaceId, mappingId, summary);
        return new RunMappingResponse("DONE", createdObjects, createdRelations, skipped, summary);
    }

    // ---------- 内部 ----------

    private String resolveText(String tenantId, OntologyMappingEntity mapping, RunMappingRequest request) {
        if (request != null && request.text() != null && !request.text().isBlank()) {
            return truncate(request.text().trim(), MAX_TEXT_CHARS);
        }
        String kbId = mapping.getSourceRef();
        if (kbId == null || kbId.isBlank()) {
            return null;
        }
        int maxChunks = request != null && request.maxChunks() != null
                ? Math.max(1, Math.min(200, request.maxChunks())) : DEFAULT_MAX_CHUNKS;
        List<KbChunkEntity> chunks = chunkRepository.findByTenantIdAndKbIdOrderBySeqAsc(tenantId, kbId);
        StringBuilder builder = new StringBuilder();
        int used = 0;
        for (KbChunkEntity chunk : chunks) {
            if (used >= maxChunks || builder.length() >= MAX_TEXT_CHARS) {
                break;
            }
            String content = chunk.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            builder.append(content).append('\n');
            used++;
        }
        return truncate(builder.toString(), MAX_TEXT_CHARS);
    }

    /** 第一阶段：实体识别与类型判定。 */
    private List<Map<String, Object>> extractObjects(String text, List<OntologyTypeEntity> types) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("从文本中抽取实体，只输出 JSON。\n\n可用的对象类型（type 用 apiName）：\n");
        int count = 0;
        for (OntologyTypeEntity type : types) {
            if (!OntologyTypeService.KIND_OBJECT.equals(type.getKind()) || count >= MAX_TYPES_IN_PROMPT) {
                continue;
            }
            prompt.append("- ").append(type.getApiName()).append("（").append(type.getDisplayName()).append("）");
            List<String> propertyNames = new ArrayList<>();
            for (var property : readDefinition(type).propertiesOrEmpty()) {
                propertyNames.add(property.apiName());
            }
            if (!propertyNames.isEmpty()) {
                prompt.append("，属性：").append(String.join("、", propertyNames));
            }
            prompt.append('\n');
            count++;
        }
        prompt.append("""

                输出格式：
                {"objects":[{"type":"对象类型apiName","name":"实体名","properties":{"属性apiName":"值"}}]}

                规则：
                1. type 必须是上面列出的 apiName；不属于任何列出的类型的一律不要输出。
                2. name 必须原样出现在文本里，不要翻译、不要概括、不要编造。
                3. properties 只填该类型声明过的属性，文本里没有的不要臆测。
                4. 同一实体只出现一次。
                5. 本节只抽实体，不要输出任何关系。

                文本：
                """);
        prompt.append(text);

        Map<String, Object> payload = callJson(prompt.toString(), "你是严谨的命名实体识别器，只输出 JSON。");
        List<Map<String, Object>> objects = asMapList(payload.get("objects"));
        return objects == null ? List.of() : objects;
    }

    /** 第二阶段：在已识别实体之间抽关系。 */
    private List<Map<String, Object>> extractRelations(String text, List<OntologyTypeEntity> types,
                                                       List<Map<String, Object>> objects) {
        if (objects.isEmpty()) {
            return List.of();
        }
        StringBuilder prompt = new StringBuilder();
        prompt.append("已知从文本中抽出的实体，请继续抽取它们之间的关系，只输出 JSON。\n\n");
        prompt.append("实体列表：\n");
        for (Map<String, Object> object : objects) {
            prompt.append("- ").append(asString(object.get("name")))
                    .append("（类型 ").append(asString(object.get("type"))).append("）\n");
        }

        prompt.append("\n可用的关系类型（type 用 apiName）：\n");
        for (OntologyTypeEntity type : types) {
            if (!OntologyTypeService.KIND_RELATION.equals(type.getKind())) {
                continue;
            }
            var spec = readDefinition(type).relationSpec();
            prompt.append("- ").append(type.getApiName()).append("（").append(type.getDisplayName()).append("）");
            if (spec != null && spec.sourceTypeApiName() != null && spec.targetTypeApiName() != null) {
                prompt.append("：").append(spec.sourceTypeApiName()).append(" → ").append(spec.targetTypeApiName());
            }
            prompt.append('\n');
        }

        prompt.append("""

                输出格式：
                {"relations":[{"type":"关系类型apiName","from":"起点实体名","to":"终点实体名"}]}

                规则：
                1. type 必须是上面列出的关系类型 apiName。
                2. from 与 to 必须严格等于实体列表里的 name，不能新造实体。
                3. 关系方向要符合关系类型定义里的 起点 → 终点。
                4. 只有文本明确表达的关系才输出，推测出来的不要输出。
                5. 没有关系时输出 {"relations":[]}。

                原文：
                """);
        prompt.append(text);

        Map<String, Object> payload = callJson(prompt.toString(), "你是严谨的关系抽取器，只输出 JSON。");
        List<Map<String, Object>> relations = asMapList(payload.get("relations"));
        return relations == null ? List.of() : relations;
    }

    /** 调模型并解析出 JSON 对象，失败时给出可读错误。 */
    private Map<String, Object> callJson(String prompt, String system) {
        StringBuilder answer = new StringBuilder();
        try {
            chatModel.stream(List.of(ModelMessage.system(system), ModelMessage.user(prompt)), answer::append);
        } catch (Exception e) {
            throw ApiException.validation("模型调用失败：" + e.getMessage());
        }
        try {
            Map<String, Object> payload = objectMapper.readValue(extractJson(answer.toString()),
                    new TypeReference<Map<String, Object>>() {
                    });
            return payload == null ? Map.of() : payload;
        } catch (Exception e) {
            throw ApiException.validation("模型输出不是合法 JSON，抽取失败");
        }
    }

    private void mapStatus(OntologyMappingEntity mapping, String status, String summary) {
        mapping.setStatus(status);
        mapping.setLastRunAt(Instant.now());
        mapping.setLastRunSummary(truncate(summary, 1024));
        mapping.setUpdatedAt(Instant.now());
        mappingRepository.save(mapping);
    }

    private Map<String, OntologyTypeEntity> typeIndex(String tenantId, String spaceId) {
        Map<String, OntologyTypeEntity> map = new LinkedHashMap<>();
        for (OntologyTypeEntity type : typeRepository
                .findByTenantIdAndSpaceIdOrderByKindAscDisplayNameAsc(tenantId, spaceId)) {
            map.put(type.getId(), type);
        }
        return map;
    }

    private MappingDto toDto(OntologyMappingEntity entity, Map<String, OntologyTypeEntity> types) {
        OntologyTypeEntity target = entity.getTargetTypeId() == null ? null : types.get(entity.getTargetTypeId());
        return new MappingDto(
                entity.getId(),
                entity.getName(),
                entity.getSourceKind(),
                entity.getSourceRef(),
                entity.getTargetTypeId(),
                target == null ? null : target.getDisplayName(),
                entity.getStatus(),
                entity.getLastRunAt(),
                entity.getLastRunSummary(),
                readMap(entity.getRulesJson()),
                entity.getCreatedAt());
    }

    private TypeDefinition readDefinition(OntologyTypeEntity type) {
        if (type.getDefinitionJson() == null || type.getDefinitionJson().isBlank()) {
            return TypeDefinition.empty();
        }
        try {
            return objectMapper.readValue(type.getDefinitionJson(), TypeDefinition.class);
        } catch (Exception e) {
            return TypeDefinition.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> asMapList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                result.add((Map<String, Object>) map);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String extractJson(String raw) {
        if (raw == null) {
            return "{}";
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return "{}";
        }
        return raw.substring(start, end + 1);
    }

    private String writeJson(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
