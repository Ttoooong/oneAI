package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.graph.GraphDtos.CreateEdgeRequest;
import com.oneai.contract.graph.GraphDtos.CreateGroupRequest;
import com.oneai.contract.graph.GraphDtos.CreateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.CreateMappingRequest;
import com.oneai.contract.graph.GraphDtos.CreatePackageRequest;
import com.oneai.contract.graph.GraphDtos.CreateSpaceRequest;
import com.oneai.contract.graph.GraphDtos.CreateTypeRequest;
import com.oneai.contract.graph.GraphDtos.EdgeDto;
import com.oneai.contract.graph.GraphDtos.ExpandRequest;
import com.oneai.contract.graph.GraphDtos.GraphSlice;
import com.oneai.contract.graph.GraphDtos.GroupDto;
import com.oneai.contract.graph.GraphDtos.HistoryDto;
import com.oneai.contract.graph.GraphDtos.InstanceDto;
import com.oneai.contract.graph.GraphDtos.IssueDto;
import com.oneai.contract.graph.GraphDtos.MappingDto;
import com.oneai.contract.graph.GraphDtos.OverviewDto;
import com.oneai.contract.graph.GraphDtos.PackageDto;
import com.oneai.contract.graph.GraphDtos.RunMappingRequest;
import com.oneai.contract.graph.GraphDtos.RunMappingResponse;
import com.oneai.contract.graph.GraphDtos.SearchResponse;
import com.oneai.contract.graph.GraphDtos.SpaceDto;
import com.oneai.contract.graph.GraphDtos.TypeDto;
import com.oneai.contract.graph.GraphDtos.UpdateInstanceRequest;
import com.oneai.contract.graph.GraphDtos.UpdateSpaceRequest;
import com.oneai.contract.graph.GraphDtos.UpdateTypeRequest;
import com.oneai.contract.graph.GraphDtos.CypherRequest;
import com.oneai.contract.graph.GraphDtos.CypherResponse;
import com.oneai.contract.graph.GraphDtos.EntityVectorResponse;
import com.oneai.contract.graph.GraphDtos.ExportBundle;
import com.oneai.contract.graph.GraphDtos.ImportRequest;
import com.oneai.contract.graph.GraphDtos.ImportResult;
import com.oneai.contract.graph.GraphDtos.RuleEvaluateRequest;
import com.oneai.contract.graph.GraphDtos.RuleEvaluationResponse;
import com.oneai.contract.graph.GraphDtos.TraceDetailDto;
import com.oneai.contract.graph.GraphDtos.TraceDto;
import com.oneai.dal.entity.OntologySpaceEntity;
import com.oneai.graph.OntologyGovernanceService;
import com.oneai.graph.OntologyGraphService;
import com.oneai.graph.OntologyGroupService;
import com.oneai.graph.OntologyHistoryService;
import com.oneai.graph.OntologyInstanceService;
import com.oneai.graph.OntologyMappingService;
import com.oneai.graph.OntologyPackageService;
import com.oneai.graph.OntologyRuleService;
import com.oneai.graph.OntologySpaceService;
import com.oneai.graph.OntologyTraceService;
import com.oneai.graph.OntologyTransferService;
import com.oneai.graph.OntologyTypeService;
import com.oneai.graph.OntologyVectorService;
import com.oneai.graph.cypher.Text2CypherService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识图谱本体 API：空间、类型、组、实例、关系、搜索、图查询、映射、治理、定义包。
 */
@RestController
@RequestMapping("/api/v1/ontology")
public class OntologyController {

    private final OntologySpaceService spaceService;
    private final OntologyTypeService typeService;
    private final OntologyGroupService groupService;
    private final OntologyInstanceService instanceService;
    private final OntologyGraphService graphService;
    private final OntologyMappingService mappingService;
    private final OntologyGovernanceService governanceService;
    private final OntologyPackageService packageService;
    private final OntologyHistoryService historyService;
    private final OntologyVectorService vectorService;
    private final Text2CypherService text2CypherService;
    private final OntologyTraceService traceService;
    private final OntologyRuleService ruleService;
    private final OntologyTransferService transferService;

    public OntologyController(OntologySpaceService spaceService,
                              OntologyTypeService typeService,
                              OntologyGroupService groupService,
                              OntologyInstanceService instanceService,
                              OntologyGraphService graphService,
                              OntologyMappingService mappingService,
                              OntologyGovernanceService governanceService,
                              OntologyPackageService packageService,
                              OntologyHistoryService historyService,
                              OntologyVectorService vectorService,
                              Text2CypherService text2CypherService,
                              OntologyTraceService traceService,
                              OntologyRuleService ruleService,
                              OntologyTransferService transferService) {
        this.spaceService = spaceService;
        this.typeService = typeService;
        this.groupService = groupService;
        this.instanceService = instanceService;
        this.graphService = graphService;
        this.mappingService = mappingService;
        this.governanceService = governanceService;
        this.packageService = packageService;
        this.historyService = historyService;
        this.vectorService = vectorService;
        this.text2CypherService = text2CypherService;
        this.traceService = traceService;
        this.ruleService = ruleService;
        this.transferService = transferService;
    }

    // ---------- 空间 ----------

    @GetMapping("/spaces")
    public ApiResult<List<SpaceDto>> listSpaces(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), spaceService.list(AuthContext.tenantId()));
    }

    @PostMapping("/spaces")
    public ApiResult<SpaceDto> createSpace(@Valid @RequestBody CreateSpaceRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                spaceService.create(AuthContext.tenantId(), request));
    }

    @GetMapping("/spaces/{spaceId}")
    public ApiResult<SpaceDto> getSpace(@PathVariable String spaceId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                spaceService.get(AuthContext.tenantId(), spaceId));
    }

    @PutMapping("/spaces/{spaceId}")
    public ApiResult<SpaceDto> updateSpace(@PathVariable String spaceId,
                                           @Valid @RequestBody UpdateSpaceRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                spaceService.update(AuthContext.tenantId(), spaceId, request));
    }

    @DeleteMapping("/spaces/{spaceId}")
    public ApiResult<Void> deleteSpace(@PathVariable String spaceId, HttpServletRequest servletRequest) {
        spaceService.delete(AuthContext.tenantId(), spaceId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @GetMapping("/spaces/{spaceId}/overview")
    public ApiResult<OverviewDto> overview(@PathVariable String spaceId, HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        OntologySpaceEntity space = spaceService.require(tenantId, spaceId);
        return ApiResult.ok(RequestIds.of(servletRequest), governanceService.overview(tenantId, space));
    }

    // ---------- 类型 ----------

    @GetMapping("/spaces/{spaceId}/types")
    public ApiResult<List<TypeDto>> listTypes(@PathVariable String spaceId,
                                              @RequestParam(required = false) String kind,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                typeService.list(AuthContext.tenantId(), spaceId, kind));
    }

    @PostMapping("/spaces/{spaceId}/types")
    public ApiResult<TypeDto> createType(@PathVariable String spaceId,
                                         @Valid @RequestBody CreateTypeRequest request,
                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                typeService.create(AuthContext.tenantId(), spaceId, request, AuthContext.userId()));
    }

    @GetMapping("/types/{typeId}")
    public ApiResult<TypeDto> getType(@PathVariable String typeId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), typeService.get(AuthContext.tenantId(), typeId));
    }

    @PutMapping("/types/{typeId}")
    public ApiResult<TypeDto> updateType(@PathVariable String typeId,
                                         @Valid @RequestBody UpdateTypeRequest request,
                                         HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = typeService.require(tenantId, typeId).getSpaceId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                typeService.update(tenantId, spaceId, typeId, request, AuthContext.userId()));
    }

    @DeleteMapping("/types/{typeId}")
    public ApiResult<Void> deleteType(@PathVariable String typeId, HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = typeService.require(tenantId, typeId).getSpaceId();
        typeService.delete(tenantId, spaceId, typeId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 类型组 ----------

    @GetMapping("/spaces/{spaceId}/groups")
    public ApiResult<List<GroupDto>> listGroups(@PathVariable String spaceId,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                groupService.list(AuthContext.tenantId(), spaceId));
    }

    @PostMapping("/spaces/{spaceId}/groups")
    public ApiResult<GroupDto> createGroup(@PathVariable String spaceId,
                                           @Valid @RequestBody CreateGroupRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                groupService.create(AuthContext.tenantId(), spaceId, request, AuthContext.userId()));
    }

    @PutMapping("/groups/{groupId}")
    public ApiResult<GroupDto> updateGroup(@PathVariable String groupId,
                                           @Valid @RequestBody CreateGroupRequest request,
                                           HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = groupService.require(tenantId, groupId).getSpaceId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                groupService.update(tenantId, spaceId, groupId, request, AuthContext.userId()));
    }

    @DeleteMapping("/groups/{groupId}")
    public ApiResult<Void> deleteGroup(@PathVariable String groupId, HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = groupService.require(tenantId, groupId).getSpaceId();
        groupService.delete(tenantId, spaceId, groupId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 实例 ----------

    @GetMapping("/spaces/{spaceId}/instances")
    public ApiResult<List<InstanceDto>> listInstances(@PathVariable String spaceId,
                                                      @RequestParam(required = false) String typeId,
                                                      HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.listInstances(AuthContext.tenantId(), spaceId, typeId));
    }

    @PostMapping("/spaces/{spaceId}/instances")
    public ApiResult<InstanceDto> createInstance(@PathVariable String spaceId,
                                                 @Valid @RequestBody CreateInstanceRequest request,
                                                 HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.createInstance(AuthContext.tenantId(), spaceId, request, AuthContext.userId()));
    }

    @GetMapping("/instances/{instanceId}")
    public ApiResult<InstanceDto> getInstance(@PathVariable String instanceId,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.getInstance(AuthContext.tenantId(), instanceId));
    }

    @PutMapping("/instances/{instanceId}")
    public ApiResult<InstanceDto> updateInstance(@PathVariable String instanceId,
                                                 @Valid @RequestBody UpdateInstanceRequest request,
                                                 HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = instanceService.requireInstance(tenantId, instanceId).getSpaceId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.updateInstance(tenantId, spaceId, instanceId, request,
                        AuthContext.userId()));
    }

    @DeleteMapping("/instances/{instanceId}")
    public ApiResult<Void> deleteInstance(@PathVariable String instanceId, HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = instanceService.requireInstance(tenantId, instanceId).getSpaceId();
        instanceService.deleteInstance(tenantId, spaceId, instanceId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 关系 ----------

    @GetMapping("/spaces/{spaceId}/edges")
    public ApiResult<List<EdgeDto>> listEdges(@PathVariable String spaceId,
                                              @RequestParam(required = false) String instanceId,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.listEdges(AuthContext.tenantId(), spaceId, instanceId));
    }

    @PostMapping("/spaces/{spaceId}/edges")
    public ApiResult<EdgeDto> createEdge(@PathVariable String spaceId,
                                         @Valid @RequestBody CreateEdgeRequest request,
                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.createEdge(AuthContext.tenantId(), spaceId, request, AuthContext.userId()));
    }

    @DeleteMapping("/edges/{edgeId}")
    public ApiResult<Void> deleteEdge(@PathVariable String edgeId, HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = instanceService.requireEdge(tenantId, edgeId).getSpaceId();
        instanceService.deleteEdge(tenantId, spaceId, edgeId, AuthContext.userId());
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 搜索与图查询 ----------

    @GetMapping("/spaces/{spaceId}/search")
    public ApiResult<SearchResponse> search(@PathVariable String spaceId,
                                            @RequestParam(name = "q", required = false) String query,
                                            @RequestParam(required = false, defaultValue = "20") int limit,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                instanceService.search(AuthContext.tenantId(), spaceId, query, limit));
    }

    @PostMapping("/spaces/{spaceId}/graph/expand")
    public ApiResult<GraphSlice> expand(@PathVariable String spaceId,
                                        @RequestBody ExpandRequest request,
                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                graphService.expand(AuthContext.tenantId(), spaceId, request));
    }

    @GetMapping("/spaces/{spaceId}/graph/engine")
    public ApiResult<Map<String, Object>> engineInfo(@PathVariable String spaceId,
                                                     HttpServletRequest servletRequest) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("engine", graphService.engineName());
        info.put("spaceId", spaceId);
        info.put("neo4jEnabled", "neo4j".equals(graphService.engineName()));
        return ApiResult.ok(RequestIds.of(servletRequest), info);
    }

    // ---------- 映射 ----------

    @GetMapping("/spaces/{spaceId}/mappings")
    public ApiResult<List<MappingDto>> listMappings(@PathVariable String spaceId,
                                                    HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mappingService.list(AuthContext.tenantId(), spaceId));
    }

    @PostMapping("/spaces/{spaceId}/mappings")
    public ApiResult<MappingDto> createMapping(@PathVariable String spaceId,
                                               @Valid @RequestBody CreateMappingRequest request,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                mappingService.create(AuthContext.tenantId(), spaceId, request));
    }

    @DeleteMapping("/mappings/{mappingId}")
    public ApiResult<Void> deleteMapping(@PathVariable String mappingId, HttpServletRequest servletRequest) {
        mappingService.delete(AuthContext.tenantId(), mappingId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/mappings/{mappingId}/run")
    public ApiResult<RunMappingResponse> runMapping(@PathVariable String mappingId,
                                                    @RequestBody(required = false) RunMappingRequest request,
                                                    HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = mappingService.require(tenantId, mappingId).getSpaceId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                mappingService.run(tenantId, spaceId, mappingId,
                        request == null ? new RunMappingRequest(null, null) : request));
    }

    // ---------- 治理 ----------

    @GetMapping("/spaces/{spaceId}/issues")
    public ApiResult<List<IssueDto>> listIssues(@PathVariable String spaceId,
                                                @RequestParam(required = false) String kind,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                governanceService.listIssues(AuthContext.tenantId(), spaceId, kind));
    }

    @PostMapping("/spaces/{spaceId}/issues/analyze")
    public ApiResult<List<IssueDto>> analyze(@PathVariable String spaceId,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                governanceService.analyze(AuthContext.tenantId(), spaceId));
    }

    @PutMapping("/issues/{issueId}/status")
    public ApiResult<IssueDto> updateIssue(@PathVariable String issueId,
                                           @RequestParam String status,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                governanceService.updateIssueStatus(AuthContext.tenantId(), issueId, status));
    }

    @PostMapping("/spaces/{spaceId}/cleanup")
    public ApiResult<Map<String, Object>> cleanup(@PathVariable String spaceId,
                                                  HttpServletRequest servletRequest) {
        var result = governanceService.cleanup(AuthContext.tenantId(), spaceId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("removedInstances", result.removedInstances());
        payload.put("removedEdges", result.removedEdges());
        payload.put("resolvedIssues", result.resolvedIssues());
        return ApiResult.ok(RequestIds.of(servletRequest), payload);
    }

    // ---------- 历史 ----------

    @GetMapping("/spaces/{spaceId}/history")
    public ApiResult<List<HistoryDto>> listHistory(@PathVariable String spaceId,
                                                   @RequestParam(required = false, defaultValue = "50") int limit,
                                                   HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                historyService.list(AuthContext.tenantId(), spaceId, limit));
    }

    // ---------- 定义包 ----------

    @GetMapping("/spaces/{spaceId}/packages")
    public ApiResult<List<PackageDto>> listPackages(@PathVariable String spaceId,
                                                    HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                packageService.list(AuthContext.tenantId(), spaceId));
    }

    @PostMapping("/spaces/{spaceId}/packages")
    public ApiResult<PackageDto> createPackage(@PathVariable String spaceId,
                                               @Valid @RequestBody CreatePackageRequest request,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                packageService.create(AuthContext.tenantId(), spaceId, request, AuthContext.userId()));
    }

    @PostMapping("/packages/{packageId}/publish")
    public ApiResult<PackageDto> publishPackage(@PathVariable String packageId,
                                                HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        String spaceId = packageService.require(tenantId, packageId).getSpaceId();
        return ApiResult.ok(RequestIds.of(servletRequest),
                packageService.publish(tenantId, spaceId, packageId, AuthContext.userId()));
    }

    @DeleteMapping("/packages/{packageId}")
    public ApiResult<Void> deletePackage(@PathVariable String packageId,
                                         HttpServletRequest servletRequest) {
        packageService.delete(AuthContext.tenantId(), packageId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 实体级语义检索 ----------

    @GetMapping("/spaces/{spaceId}/vector-search")
    public ApiResult<EntityVectorResponse> vectorSearch(@PathVariable String spaceId,
                                                        @RequestParam(name = "q", required = false) String query,
                                                        @RequestParam(required = false) String typeId,
                                                        @RequestParam(required = false, defaultValue = "10") int topK,
                                                        HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                vectorService.search(AuthContext.tenantId(), spaceId, query, typeId, topK));
    }

    // ---------- Text2Cypher ----------

    @PostMapping("/spaces/{spaceId}/cypher")
    public ApiResult<CypherResponse> cypher(@PathVariable String spaceId,
                                            @RequestBody CypherRequest request,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                text2CypherService.ask(AuthContext.tenantId(), spaceId,
                        request == null ? null : request.question(),
                        request == null ? null : request.cypher(),
                        request == null ? null : request.limit()));
    }

    @GetMapping("/spaces/{spaceId}/cypher/schema")
    public ApiResult<Map<String, Object>> cypherSchema(@PathVariable String spaceId,
                                                       HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                text2CypherService.describeSchema(AuthContext.tenantId(), spaceId));
    }

    // ---------- 推理路径追溯 ----------

    @GetMapping("/spaces/{spaceId}/traces")
    public ApiResult<List<TraceDto>> listTraces(@PathVariable String spaceId,
                                                @RequestParam(required = false, defaultValue = "50") int limit,
                                                HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                traceService.list(AuthContext.tenantId(), spaceId, limit));
    }

    @GetMapping("/traces/{traceId}")
    public ApiResult<TraceDetailDto> getTrace(@PathVariable String traceId,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                traceService.detail(AuthContext.tenantId(), traceId));
    }

    @DeleteMapping("/spaces/{spaceId}/traces")
    public ApiResult<Void> clearTraces(@PathVariable String spaceId, HttpServletRequest servletRequest) {
        traceService.clear(AuthContext.tenantId(), spaceId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    // ---------- 规则约束与推理 ----------

    @PostMapping("/spaces/{spaceId}/rules/evaluate")
    public ApiResult<RuleEvaluationResponse> evaluateRules(@PathVariable String spaceId,
                                                           @Valid @RequestBody RuleEvaluateRequest request,
                                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                ruleService.evaluateInstance(AuthContext.tenantId(), spaceId, request.instanceId()));
    }

    @PostMapping("/types/{typeId}/actions/evaluate")
    public ApiResult<RuleEvaluationResponse> evaluateAction(@PathVariable String typeId,
                                                            @RequestBody(required = false) Map<String, Object> properties,
                                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                ruleService.evaluateAction(AuthContext.tenantId(), typeId,
                        properties == null ? Map.of() : properties));
    }

    // ---------- 导入导出 ----------

    @GetMapping("/spaces/{spaceId}/export")
    public ApiResult<ExportBundle> exportSpace(@PathVariable String spaceId,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                transferService.export(AuthContext.tenantId(), spaceId));
    }

    @PostMapping("/spaces/{spaceId}/import")
    public ApiResult<ImportResult> importSpace(@PathVariable String spaceId,
                                               @RequestBody ImportRequest request,
                                               HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                transferService.importBundle(AuthContext.tenantId(), spaceId,
                        request == null ? null : request.bundle(),
                        request != null && Boolean.TRUE.equals(request.overwrite())));
    }
}
