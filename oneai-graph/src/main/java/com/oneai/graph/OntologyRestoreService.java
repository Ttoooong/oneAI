package com.oneai.graph;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.ActionSpec;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateGroupRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.CreateTypeRequest;
import com.oneai.contract.graph.GraphDtos.FunctionSpec;
import com.oneai.contract.graph.GraphDtos.ProcessSpec;
import com.oneai.contract.graph.GraphDtos.PropertyDef;
import com.oneai.contract.graph.GraphDtos.RelationSpec;
import com.oneai.contract.graph.GraphDtos.ResponsibilitySpec;
import com.oneai.contract.graph.GraphDtos.RestoreResult;
import com.oneai.contract.graph.GraphDtos.RuleSpec;
import com.oneai.contract.graph.GraphDtos.UpdateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.UpdateTypeRequest;
import com.oneai.dal.entity.OntologyHistoryEntity;
import com.oneai.dal.repo.OntologyHistoryRepository;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 历史回滚：把某条历史记录对应的对象恢复到变更前 / 变更后的形态。
 *
 * <p>支持类型、实例、关系、类型组四类对象；映射、定义包、空间涉及级联删除，
 * 不做自动回滚，避免一次误操作放大成大面积数据丢失。</p>
 */
@Service
public class OntologyRestoreService {

    private static final Logger log = LoggerFactory.getLogger(OntologyRestoreService.class);

    private final OntologyHistoryRepository historyRepository;
    private final OntologyTypeService typeService;
    private final OntologyInstanceService instanceService;
    private final OntologyGroupService groupService;
    private final ObjectMapper objectMapper;

    public OntologyRestoreService(OntologyHistoryRepository historyRepository,
                                  OntologyTypeService typeService,
                                  OntologyInstanceService instanceService,
                                  OntologyGroupService groupService,
                                  ObjectMapper objectMapper) {
        this.historyRepository = historyRepository;
        this.typeService = typeService;
        this.instanceService = instanceService;
        this.groupService = groupService;
        this.objectMapper = objectMapper;
    }

    /**
     * 按历史记录 ID 回滚：空间从历史记录里推导，调用方无需再传。
     */
    @Transactional
    public RestoreResult restore(String tenantId, String historyId, String operatorId) {
        OntologyHistoryEntity record = historyRepository.findByIdAndTenantId(historyId, tenantId)
                .orElseThrow(() -> ApiException.notFound("历史记录不存在"));
        return restore(tenantId, record.getSpaceId(), historyId, operatorId);
    }

    @Transactional
    public RestoreResult restore(String tenantId, String spaceId, String historyId, String operatorId) {
        OntologyHistoryEntity record = historyRepository.findByIdAndTenantId(historyId, tenantId)
                .orElseThrow(() -> ApiException.notFound("历史记录不存在"));
        if (!record.getSpaceId().equals(spaceId)) {
            throw ApiException.validation("历史记录不属于当前空间");
        }
        String targetKind = record.getTargetKind() == null ? "" : record.getTargetKind().toUpperCase();
        String action = record.getAction() == null ? "" : record.getAction().toUpperCase();
        String message = switch (targetKind) {
            case "TYPE" -> restoreType(tenantId, spaceId, record, action, operatorId);
            case "INSTANCE" -> restoreInstance(tenantId, spaceId, record, action, operatorId);
            case "EDGE" -> restoreEdge(tenantId, spaceId, record, action, operatorId);
            case "GROUP" -> restoreGroup(tenantId, spaceId, record, action, operatorId);
            default -> throw ApiException.validation("该类型的历史暂不支持回滚：" + targetKind);
        };
        log.info("历史回滚完成 tenant={} target={} id={} action={}", tenantId, targetKind,
                record.getTargetId(), action);
        return new RestoreResult(targetKind, record.getTargetId(), action, message);
    }

    // ---------- 分类型回滚 ----------

    private String restoreType(String tenantId, String spaceId, OntologyHistoryEntity record,
                               String action, String operatorId) {
        Map<String, Object> before = readMap(record.getBeforeJson());
        switch (action) {
            case "UPDATE" -> {
                requireBefore(before, record);
                OntologyTypeService type = typeService;
                type.update(tenantId, spaceId, record.getTargetId(), new UpdateTypeRequest(
                        str(before.get("displayName")),
                        str(before.get("description")),
                        str(before.get("groupId")),
                        str(before.get("status")),
                        toList(before.get("properties"), PropertyDef.class),
                        toObject(before.get("relationSpec"), RelationSpec.class),
                        toObject(before.get("actionSpec"), ActionSpec.class),
                        toObject(before.get("functionSpec"), FunctionSpec.class),
                        toObject(before.get("ruleSpec"), RuleSpec.class),
                        toObject(before.get("responsibilitySpec"), ResponsibilitySpec.class),
                        toObject(before.get("processSpec"), ProcessSpec.class)), operatorId);
                return "类型已恢复到变更前";
            }
            case "DELETE" -> {
                requireBefore(before, record);
                String apiName = str(before.get("apiName"));
                typeService.findByApiName(tenantId, spaceId, apiName).ifPresent(existing -> {
                    throw ApiException.conflict("当前空间已存在同名类型 " + apiName + "，无法恢复");
                });
                typeService.create(tenantId, spaceId, new CreateTypeRequest(
                        str(before.get("kind")),
                        apiName,
                        str(before.get("displayName")),
                        str(before.get("description")),
                        str(before.get("groupId")),
                        toList(before.get("properties"), PropertyDef.class),
                        toObject(before.get("relationSpec"), RelationSpec.class),
                        toObject(before.get("actionSpec"), ActionSpec.class),
                        toObject(before.get("functionSpec"), FunctionSpec.class),
                        toObject(before.get("ruleSpec"), RuleSpec.class),
                        toObject(before.get("responsibilitySpec"), ResponsibilitySpec.class),
                        toObject(before.get("processSpec"), ProcessSpec.class)), operatorId);
                return "类型已重建";
            }
            default -> throw ApiException.validation("类型的新建操作不支持回滚（会连带删除实例）");
        }
    }

    private String restoreInstance(String tenantId, String spaceId, OntologyHistoryEntity record,
                                   String action, String operatorId) {
        Map<String, Object> before = readMap(record.getBeforeJson());
        switch (action) {
            case "UPDATE" -> {
                requireBefore(before, record);
                instanceService.updateInstance(tenantId, spaceId, record.getTargetId(),
                        new UpdateInstanceRequest(str(before.get("title")), toMap(before.get("properties"))),
                        operatorId);
                return "实例已恢复到变更前";
            }
            case "DELETE" -> {
                requireBefore(before, record);
                instanceService.createInstance(tenantId, spaceId, new CreateInstanceRequest(
                        str(before.get("typeId")),
                        str(before.get("businessKey")),
                        str(before.get("title")),
                        toMap(before.get("properties"))), operatorId);
                return "实例已重建";
            }
            case "CREATE" -> {
                instanceService.deleteInstance(tenantId, spaceId, record.getTargetId(), operatorId);
                return "新建的实例已删除";
            }
            default -> throw ApiException.validation("不支持的实例回滚操作：" + action);
        }
    }

    private String restoreEdge(String tenantId, String spaceId, OntologyHistoryEntity record,
                               String action, String operatorId) {
        Map<String, Object> before = readMap(record.getBeforeJson());
        switch (action) {
            case "CREATE" -> {
                instanceService.deleteEdge(tenantId, spaceId, record.getTargetId(), operatorId);
                return "新建的关系已删除";
            }
            case "DELETE" -> {
                requireBefore(before, record);
                instanceService.createEdge(tenantId, spaceId, new CreateEdgeRequest(
                        str(before.get("relationTypeId")),
                        str(before.get("fromId")),
                        str(before.get("toId")),
                        toMap(before.get("properties"))), operatorId);
                return "关系已重建";
            }
            default -> throw ApiException.validation("不支持的关系回滚操作：" + action);
        }
    }

    private String restoreGroup(String tenantId, String spaceId, OntologyHistoryEntity record,
                                String action, String operatorId) {
        Map<String, Object> before = readMap(record.getBeforeJson());
        switch (action) {
            case "UPDATE" -> {
                requireBefore(before, record);
                groupService.update(tenantId, spaceId, record.getTargetId(), new CreateGroupRequest(
                        str(before.get("groupKey")),
                        str(before.get("name")),
                        str(before.get("description")),
                        intOrNull(before.get("sortOrder"))), operatorId);
                return "类型组已恢复到变更前";
            }
            case "DELETE" -> {
                requireBefore(before, record);
                groupService.create(tenantId, spaceId, new CreateGroupRequest(
                        str(before.get("groupKey")),
                        str(before.get("name")),
                        str(before.get("description")),
                        intOrNull(before.get("sortOrder"))), operatorId);
                return "类型组已重建";
            }
            default -> throw ApiException.validation("类型组的新建操作不支持回滚");
        }
    }

    // ---------- 内部 ----------

    private void requireBefore(Map<String, Object> before, OntologyHistoryEntity record) {
        if (before.isEmpty()) {
            throw ApiException.validation("历史记录缺少变更前快照，无法回滚");
        }
        if (record.getTargetId() == null || record.getTargetId().isBlank()) {
            throw ApiException.validation("历史记录缺少目标对象 ID，无法回滚");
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : Map.of();
    }

    private <T> T toObject(Object value, Class<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(value, type);
        } catch (Exception e) {
            return null;
        }
    }

    private <T> List<T> toList(Object value, Class<T> type) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        try {
            return objectMapper.convertValue(list,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, type));
        } catch (Exception e) {
            return List.of();
        }
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private Integer intOrNull(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
