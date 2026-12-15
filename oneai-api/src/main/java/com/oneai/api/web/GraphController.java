package com.oneai.api.web;

import com.oneai.account.AuditService;
import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.common.error.ApiException;
import com.oneai.contract.graph.GraphDtos.GraphIngestView;
import com.oneai.contract.graph.GraphDtos.GraphSearchRequest;
import com.oneai.contract.graph.GraphDtos.GraphSearchView;
import com.oneai.contract.graph.GraphDtos.GraphStatsView;
import com.oneai.contract.graph.GraphDtos.GraphView;
import com.oneai.contract.graph.GraphDtos.IngestGraphRequest;
import com.oneai.graph.GraphService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识图谱 API：图谱查看、抽取入库、图谱增强检索与清理。
 */
@RestController
@RequestMapping("/api/v1/knowledge-bases/{kbId}/graph")
public class GraphController {

    private final GraphService graphService;
    private final AuditService auditService;

    public GraphController(GraphService graphService, AuditService auditService) {
        this.graphService = graphService;
        this.auditService = auditService;
    }

    @GetMapping
    public ApiResult<GraphView> graph(@PathVariable String kbId, HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request), graphService.graph(AuthContext.tenantId(), kbId));
    }

    @GetMapping("/stats")
    public ApiResult<GraphStatsView> stats(@PathVariable String kbId, HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request),
                graphService.stats(AuthContext.tenantId(), kbId));
    }

    /** 抽取入库：传 text 直接抽取，或传 documentId 对整篇文档的所有分块抽取。 */
    @PostMapping("/ingest")
    public ApiResult<GraphIngestView> ingest(@PathVariable String kbId,
                                             @RequestBody(required = false) IngestGraphRequest body,
                                             HttpServletRequest request) {
        String tenantId = AuthContext.tenantId();
        boolean hasText = body != null && body.text() != null && !body.text().isBlank();
        boolean hasDocument = body != null && body.documentId() != null
                && !body.documentId().isBlank();
        if (!hasText && !hasDocument) {
            throw ApiException.validation("请提供 text 或 documentId");
        }
        GraphIngestView view = hasDocument
                ? graphService.ingestDocument(tenantId, kbId, body.documentId().trim())
                : graphService.ingestText(tenantId, kbId, null, body.text());
        auditService.record(tenantId, AuthContext.userId(), "graph.ingest", "knowledge_base", kbId,
                RequestIds.of(request), Map.of("entities", view.entities(),
                        "relations", view.relations()));
        return ApiResult.ok(RequestIds.of(request), view);
    }

    @PostMapping("/search")
    public ApiResult<GraphSearchView> search(@PathVariable String kbId,
                                             @Valid @RequestBody GraphSearchRequest body,
                                             HttpServletRequest request) {
        return ApiResult.ok(RequestIds.of(request), graphService.search(AuthContext.tenantId(),
                kbId, body.query(), body.depth()));
    }

    @DeleteMapping
    public ApiResult<Void> delete(@PathVariable String kbId, HttpServletRequest request) {
        graphService.deleteGraph(AuthContext.tenantId(), kbId);
        auditService.record(AuthContext.tenantId(), AuthContext.userId(), "graph.delete",
                "knowledge_base", kbId, RequestIds.of(request), Map.of());
        return ApiResult.ok(RequestIds.of(request), null);
    }
}
