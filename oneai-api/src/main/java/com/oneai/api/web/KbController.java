package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.kb.KbDtos.AddMemberRequest;
import com.oneai.contract.kb.KbDtos.AnnotationView;
import com.oneai.contract.kb.KbDtos.ChunkView;
import com.oneai.contract.kb.KbDtos.CreateAnnotationRequest;
import com.oneai.contract.kb.KbDtos.CreateChunkRequest;
import com.oneai.contract.kb.KbDtos.CreateKbRequest;
import com.oneai.contract.kb.KbDtos.CreateWebSourceRequest;
import com.oneai.contract.kb.KbDtos.DocumentView;
import com.oneai.contract.kb.KbDtos.IngestFileRequest;
import com.oneai.contract.kb.KbDtos.IngestLinkRequest;
import com.oneai.contract.kb.KbDtos.IngestTextRequest;
import com.oneai.contract.kb.KbDtos.KbView;
import com.oneai.contract.kb.KbDtos.MemberView;
import com.oneai.contract.kb.KbDtos.SearchRequest;
import com.oneai.contract.kb.KbDtos.SearchResponse;
import com.oneai.contract.kb.KbDtos.TrainingJobView;
import com.oneai.contract.kb.KbDtos.UpdateChunkRequest;
import com.oneai.contract.kb.KbDtos.WebSourceView;
import com.oneai.contract.kb.KbDtos.UpdateKbRequest;
import com.oneai.dal.entity.KnowledgeBaseEntity;
import com.oneai.kb.KbAnnotationService;
import com.oneai.kb.KbMemberService;
import com.oneai.kb.KbService;
import com.oneai.kb.KbWebSourceService;
import com.oneai.kb.RetrievalService;
import com.oneai.kb.TrainingQueue;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识库 API：知识库、文档、分块、检索与成员。
 */
@RestController
@RequestMapping("/api/v1/knowledge-bases")
public class KbController {

    private final KbService kbService;
    private final RetrievalService retrievalService;
    private final KbMemberService memberService;
    private final TrainingQueue trainingQueue;
    private final KbWebSourceService webSourceService;
    private final KbAnnotationService annotationService;

    public KbController(KbService kbService, RetrievalService retrievalService,
                        KbMemberService memberService, TrainingQueue trainingQueue,
                        KbWebSourceService webSourceService, KbAnnotationService annotationService) {
        this.kbService = kbService;
        this.retrievalService = retrievalService;
        this.memberService = memberService;
        this.trainingQueue = trainingQueue;
        this.webSourceService = webSourceService;
        this.annotationService = annotationService;
    }

    @GetMapping
    public ApiResult<List<KbView>> list(HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.list(AuthContext.tenantId()));
    }

    @PostMapping
    public ApiResult<KbView> create(@Valid @RequestBody CreateKbRequest request,
                                    HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.create(AuthContext.tenantId(), request));
    }

    @GetMapping("/{kbId}")
    public ApiResult<KbView> get(@PathVariable String kbId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.view(AuthContext.tenantId(), kbId));
    }

    @PutMapping("/{kbId}")
    public ApiResult<KbView> update(@PathVariable String kbId, @Valid @RequestBody UpdateKbRequest request,
                                    HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.update(AuthContext.tenantId(), kbId, request));
    }

    @DeleteMapping("/{kbId}")
    public ApiResult<Void> delete(@PathVariable String kbId, HttpServletRequest servletRequest) {
        kbService.delete(AuthContext.tenantId(), kbId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    /** 目录树移动：parentId 为空表示移到根目录。 */
    @PutMapping("/{kbId}/move")
    public ApiResult<KbView> move(@PathVariable String kbId,
                                  @RequestParam(required = false) String parentId,
                                  HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.move(AuthContext.tenantId(), kbId, parentId));
    }

    @GetMapping("/{kbId}/web-sources")
    public ApiResult<List<WebSourceView>> webSources(@PathVariable String kbId,
                                                     HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                webSourceService.list(AuthContext.tenantId(), kbId));
    }

    @PostMapping("/{kbId}/web-sources")
    public ApiResult<WebSourceView> createWebSource(@PathVariable String kbId,
                                                    @Valid @RequestBody CreateWebSourceRequest request,
                                                    HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                webSourceService.create(AuthContext.tenantId(), kbId, request));
    }

    @PostMapping("/{kbId}/web-sources/{sourceId}/sync")
    public ApiResult<WebSourceView> syncWebSource(@PathVariable String kbId,
                                                  @PathVariable String sourceId,
                                                  HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                webSourceService.syncNow(AuthContext.tenantId(), kbId, sourceId));
    }

    @DeleteMapping("/{kbId}/web-sources/{sourceId}")
    public ApiResult<Void> deleteWebSource(@PathVariable String kbId, @PathVariable String sourceId,
                                           HttpServletRequest servletRequest) {
        webSourceService.delete(AuthContext.tenantId(), kbId, sourceId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @GetMapping("/{kbId}/annotations")
    public ApiResult<List<AnnotationView>> annotations(@PathVariable String kbId,
                                                       HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                annotationService.list(AuthContext.tenantId(), kbId));
    }

    @PostMapping("/{kbId}/annotations")
    public ApiResult<AnnotationView> annotate(@PathVariable String kbId,
                                              @Valid @RequestBody CreateAnnotationRequest request,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), annotationService.create(
                AuthContext.tenantId(), AuthContext.userId(), kbId, request));
    }

    @PostMapping("/{kbId}/annotations/{annotationId}/apply")
    public ApiResult<AnnotationView> applyAnnotation(@PathVariable String kbId,
                                                     @PathVariable String annotationId,
                                                     HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                annotationService.apply(AuthContext.tenantId(), kbId, annotationId));
    }

    @PostMapping("/{kbId}/annotations/{annotationId}/reject")
    public ApiResult<AnnotationView> rejectAnnotation(@PathVariable String kbId,
                                                      @PathVariable String annotationId,
                                                      HttpServletRequest servletRequest) {
        AuthContext.requireAdmin();
        return ApiResult.ok(RequestIds.of(servletRequest),
                annotationService.reject(AuthContext.tenantId(), kbId, annotationId));
    }

    @PostMapping("/{kbId}/documents/text")
    public ApiResult<DocumentView> ingest(@PathVariable String kbId,
                                          @Valid @RequestBody IngestTextRequest request,
                                          HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.ingestText(AuthContext.tenantId(),
                AuthContext.userId(), kbId, request));
    }

    @PostMapping("/{kbId}/documents/file")
    public ApiResult<DocumentView> ingestFile(@PathVariable String kbId,
                                              @Valid @RequestBody IngestFileRequest request,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.ingestFile(AuthContext.tenantId(),
                AuthContext.userId(), kbId, request.fileId(), request.folderId(), request.tags()));
    }

    @PostMapping("/{kbId}/documents/link")
    public ApiResult<DocumentView> ingestLink(@PathVariable String kbId,
                                              @Valid @RequestBody IngestLinkRequest request,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.ingestLink(AuthContext.tenantId(),
                AuthContext.userId(), kbId, request.url(), request.folderId(), request.tags()));
    }

    @GetMapping("/{kbId}/documents")
    public ApiResult<List<DocumentView>> documents(@PathVariable String kbId,
                                                   HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.listDocuments(AuthContext.tenantId(), kbId));
    }

    @DeleteMapping("/{kbId}/documents/{documentId}")
    public ApiResult<Void> deleteDocument(@PathVariable String kbId, @PathVariable String documentId,
                                          HttpServletRequest servletRequest) {
        kbService.deleteDocument(AuthContext.tenantId(), kbId, documentId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{kbId}/documents/{documentId}/retrain")
    public ApiResult<DocumentView> retrain(@PathVariable String kbId, @PathVariable String documentId,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), kbService.retrain(AuthContext.tenantId(),
                AuthContext.userId(), kbId, documentId));
    }

    /** 提交异步训练任务。 */
    @PostMapping("/{kbId}/documents/{documentId}/training-jobs")
    public ApiResult<TrainingJobView> trainAsync(@PathVariable String kbId, @PathVariable String documentId,
                                                 HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest), trainingQueue.enqueue(AuthContext.tenantId(),
                AuthContext.userId(), kbId, documentId));
    }

    @GetMapping("/{kbId}/training-jobs")
    public ApiResult<List<TrainingJobView>> trainingJobs(@PathVariable String kbId,
                                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                trainingQueue.list(AuthContext.tenantId(), kbId));
    }

    @GetMapping("/{kbId}/documents/{documentId}/chunks")
    public ApiResult<List<ChunkView>> chunks(@PathVariable String kbId, @PathVariable String documentId,
                                             HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.listChunks(AuthContext.tenantId(), kbId, documentId));
    }

    @PostMapping("/{kbId}/documents/{documentId}/chunks")
    public ApiResult<ChunkView> addChunk(@PathVariable String kbId, @PathVariable String documentId,
                                         @Valid @RequestBody CreateChunkRequest request,
                                         HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.addChunk(AuthContext.tenantId(), kbId, documentId, request));
    }

    @PutMapping("/{kbId}/chunks/{chunkId}")
    public ApiResult<ChunkView> updateChunk(@PathVariable String kbId, @PathVariable String chunkId,
                                            @RequestBody UpdateChunkRequest request,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                kbService.updateChunk(AuthContext.tenantId(), kbId, chunkId, request));
    }

    @DeleteMapping("/{kbId}/chunks/{chunkId}")
    public ApiResult<Void> deleteChunk(@PathVariable String kbId, @PathVariable String chunkId,
                                       HttpServletRequest servletRequest) {
        kbService.deleteChunk(AuthContext.tenantId(), kbId, chunkId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }

    @PostMapping("/{kbId}/search")
    public ApiResult<SearchResponse> search(@PathVariable String kbId,
                                            @Valid @RequestBody SearchRequest request,
                                            HttpServletRequest servletRequest) {
        String tenantId = AuthContext.tenantId();
        // 先校验知识库归属，跨租户访问统一返回 404，避免暴露资源是否存在。
        KnowledgeBaseEntity entity = kbService.require(tenantId, kbId);
        return ApiResult.ok(RequestIds.of(servletRequest),
                retrievalService.search(tenantId, List.of(kbId), request, kbService.settingsOf(entity)));
    }

    @GetMapping("/{kbId}/members")
    public ApiResult<List<MemberView>> members(@PathVariable String kbId, HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                memberService.list(AuthContext.tenantId(), kbId));
    }

    @PostMapping("/{kbId}/members")
    public ApiResult<MemberView> addMember(@PathVariable String kbId,
                                           @Valid @RequestBody AddMemberRequest request,
                                           HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                memberService.add(AuthContext.tenantId(), kbId, request));
    }

    @PutMapping("/{kbId}/members/{memberId}")
    public ApiResult<MemberView> changeRole(@PathVariable String kbId, @PathVariable String memberId,
                                            @RequestParam String role,
                                            HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                memberService.changeRole(AuthContext.tenantId(), kbId, memberId, role));
    }

    @DeleteMapping("/{kbId}/members/{memberId}")
    public ApiResult<Void> removeMember(@PathVariable String kbId, @PathVariable String memberId,
                                        HttpServletRequest servletRequest) {
        memberService.remove(AuthContext.tenantId(), kbId, memberId);
        return ApiResult.ok(RequestIds.of(servletRequest), null);
    }
}
