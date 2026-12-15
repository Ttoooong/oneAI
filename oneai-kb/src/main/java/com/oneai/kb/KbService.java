package com.oneai.kb;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.EmbeddingModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.contract.kb.KbDtos.ChunkView;
import com.oneai.contract.kb.KbDtos.CreateChunkRequest;
import com.oneai.contract.kb.KbDtos.CreateKbRequest;
import com.oneai.contract.kb.KbDtos.DocumentView;
import com.oneai.contract.kb.KbDtos.IngestTextRequest;
import com.oneai.contract.kb.KbDtos.KbSettings;
import com.oneai.contract.kb.KbDtos.KbView;
import com.oneai.contract.kb.KbDtos.UpdateChunkRequest;
import com.oneai.contract.kb.KbDtos.UpdateKbRequest;
import com.oneai.dal.entity.FileEntity;
import com.oneai.dal.entity.KbChunkEntity;
import com.oneai.dal.entity.KbDocumentEntity;
import com.oneai.dal.entity.KnowledgeBaseEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.FileRepository;
import com.oneai.dal.repo.KbChunkRepository;
import com.oneai.dal.repo.KbDocumentRepository;
import com.oneai.dal.repo.KnowledgeBaseRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.kb.vector.VectorRecord;
import com.oneai.kb.vector.VectorStore;
import com.oneai.storage.ObjectStorage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 知识库服务：知识库、文档、分块与训练流程。
 *
 * <p>训练链路：解析文本 -> 按策略分块 -> （可选）QA 生成 -> 批量向量化 -> 写向量库 -> 落库分块。
 * 向量化使用真实语义模型，因此检索质量由模型与分块策略共同决定。
 */
@Service
public class KbService {

    private static final Logger log = LoggerFactory.getLogger(KbService.class);

    private static final int MAX_RAW_CONTENT = 400_000;
    private static final Pattern JSON_ARRAY = Pattern.compile("\\[[\\s\\S]*]");

    private final KnowledgeBaseRepository kbRepository;
    private final KbDocumentRepository documentRepository;
    private final KbChunkRepository chunkRepository;
    private final FileRepository fileRepository;
    private final UsageRecordRepository usageRepository;
    private final EmbeddingModel embeddingModel;
    private final ChatModel chatModel;
    private final VectorStore vectorStore;
    private final TextChunker textChunker;
    private final ObjectStorage objectStorage;
    private final ObjectMapper objectMapper;

    public KbService(KnowledgeBaseRepository kbRepository,
                     KbDocumentRepository documentRepository,
                     KbChunkRepository chunkRepository,
                     FileRepository fileRepository,
                     UsageRecordRepository usageRepository,
                     EmbeddingModel embeddingModel,
                     ChatModel chatModel,
                     VectorStore vectorStore,
                     TextChunker textChunker,
                     ObjectStorage objectStorage,
                     ObjectMapper objectMapper) {
        this.kbRepository = kbRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.fileRepository = fileRepository;
        this.usageRepository = usageRepository;
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.vectorStore = vectorStore;
        this.textChunker = textChunker;
        this.objectStorage = objectStorage;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public KbView create(String tenantId, CreateKbRequest request) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setName(request.name().strip());
        entity.setDescription(request.description());
        entity.setEmbeddingModel(embeddingModel.name());
        entity.setEmbeddingDim(embeddingModel.dimension());
        entity.setStatus("ACTIVE");
        entity.setType(normalizeType(request.type()));
        entity.setParentId(request.parentId());
        entity.setSettings(writeSettings(mergeSettings(null, request.settings())));
        entity.setTags(writeTags(request.tags()));
        Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        kbRepository.save(entity);
        return toView(entity, 0, 0);
    }

    @Transactional
    public KbView update(String tenantId, String kbId, UpdateKbRequest request) {
        KnowledgeBaseEntity entity = require(tenantId, kbId);
        if (request.name() != null && !request.name().isBlank()) {
            entity.setName(request.name().strip());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.settings() != null) {
            entity.setSettings(writeSettings(mergeSettings(readSettings(entity.getSettings()), request.settings())));
        }
        if (request.tags() != null) {
            entity.setTags(writeTags(request.tags()));
        }
        entity.setUpdatedAt(Instant.now());
        kbRepository.save(entity);
        return toView(entity,
                documentRepository.countByTenantIdAndKbId(tenantId, kbId),
                chunkRepository.countByTenantIdAndKbId(tenantId, kbId));
    }

    @Transactional
    public void delete(String tenantId, String kbId) {
        KnowledgeBaseEntity entity = require(tenantId, kbId);
        for (KbDocumentEntity document : documentRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId)) {
            vectorStore.deleteByDocument(tenantId, document.getId());
            chunkRepository.deleteByTenantIdAndDocumentId(tenantId, document.getId());
            documentRepository.delete(document);
        }
        kbRepository.delete(entity);
    }

    @Transactional(readOnly = true)
    public List<KbView> list(String tenantId) {
        List<KbView> result = new ArrayList<>();
        for (KnowledgeBaseEntity entity : kbRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)) {
            long documents = documentRepository.countByTenantIdAndKbId(tenantId, entity.getId());
            long chunks = chunkRepository.countByTenantIdAndKbId(tenantId, entity.getId());
            result.add(toView(entity, documents, chunks));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public KnowledgeBaseEntity require(String tenantId, String kbId) {
        return kbRepository.findByIdAndTenantId(kbId, tenantId)
                .orElseThrow(() -> ApiException.notFound("知识库不存在"));
    }

    @Transactional(readOnly = true)
    public KbView view(String tenantId, String kbId) {
        KnowledgeBaseEntity entity = require(tenantId, kbId);
        return toView(entity,
                documentRepository.countByTenantIdAndKbId(tenantId, kbId),
                chunkRepository.countByTenantIdAndKbId(tenantId, kbId));
    }

    @Transactional(readOnly = true)
    public KbSettings settingsOf(KnowledgeBaseEntity entity) {
        return readSettings(entity.getSettings());
    }

    public DocumentView ingestText(String tenantId, String userId, String kbId, IngestTextRequest request) {
        KnowledgeBaseEntity kb = require(tenantId, kbId);
        return ingest(tenantId, userId, kb, request.name(), request.content(), "TEXT", null,
                request.folderId(), request.tags());
    }

    public DocumentView ingestFile(String tenantId, String userId, String kbId, String fileId,
                                   String folderId, List<String> tags) {
        KnowledgeBaseEntity kb = require(tenantId, kbId);
        FileEntity file = fileRepository.findByIdAndTenantId(fileId, tenantId)
                .orElseThrow(() -> ApiException.notFound("文件不存在"));
        byte[] bytes = objectStorage.get(tenantId, file.getObjectKey());
        if (TextExtractor.isImage(file.getFilename(), file.getContentType())) {
            // 图片无法直接抽取文本，生成占位分块供人工补录描述，避免上传后直接失败。
            String placeholder = "图片文件：" + file.getFilename()
                    + "\n（当前未配置多模态解析，请在分块中补充图片描述后重新训练）";
            return ingest(tenantId, userId, kb, file.getFilename(), placeholder, "IMAGE", file.getId(),
                    folderId, tags);
        }
        List<TextExtractor.PageText> pages =
                TextExtractor.extractPages(file.getFilename(), file.getContentType(), bytes);
        String content;
        if (pages.size() == 1 && pages.get(0).pageNo() == null) {
            content = pages.get(0).text();
        } else {
            StringBuilder sb = new StringBuilder();
            for (TextExtractor.PageText page : pages) {
                sb.append("\n\n<!--page:").append(page.pageNo()).append("-->\n\n").append(page.text());
            }
            content = sb.toString().strip();
        }
        if (content.isBlank()) {
            throw ApiException.validation("文件内容为空或无法解析出文本");
        }
        return ingest(tenantId, userId, kb, file.getFilename(), content, "FILE", file.getId(), folderId, tags);
    }

    /**
     * 网页数据源同步：首次创建文档，之后更新同一文档并按需重建，内容未变化时由调用方跳过。
     */
    public DocumentView upsertWebDocument(String tenantId, String userId, String kbId, String name,
                                          String content, String documentId) {
        KnowledgeBaseEntity kb = require(tenantId, kbId);
        if (documentId == null || documentId.isBlank()) {
            return ingest(tenantId, userId, kb, name, content, "WEBSITE", null, null, List.of());
        }
        KbDocumentEntity document = documentRepository.findByIdAndTenantId(documentId, tenantId)
                .orElse(null);
        if (document == null) {
            return ingest(tenantId, userId, kb, name, content, "WEBSITE", null, null, List.of());
        }
        vectorStore.deleteByDocument(tenantId, document.getId());
        chunkRepository.deleteByTenantIdAndDocumentId(tenantId, document.getId());
        document.setName(name);
        document.setRawContent(content);
        document.setCharCount(content.length());
        document.setChunkCount(0);
        document.setStatus("PROCESSING");
        document.setErrorMessage(null);
        document.setUpdatedAt(Instant.now());
        documentRepository.save(document);
        try {
            train(tenantId, userId, kb, document, readSettings(kb.getSettings()));
            document.setStatus("READY");
        } catch (RuntimeException ex) {
            document.setStatus("FAILED");
            document.setErrorMessage(truncate(ex.getMessage(), 1000));
            documentRepository.save(document);
            throw ex;
        }
        document.setUpdatedAt(Instant.now());
        documentRepository.save(document);
        return toDocumentView(document);
    }

    /** 目录移动：只允许挂到文件夹下，并拒绝形成环。 */
    @Transactional
    public KbView move(String tenantId, String kbId, String parentId) {
        KnowledgeBaseEntity entity = require(tenantId, kbId);
        String target = parentId == null || parentId.isBlank() ? null : parentId.strip();
        if (target != null) {
            if (target.equals(kbId)) {
                throw ApiException.validation("不能移动到自身");
            }
            KnowledgeBaseEntity parent = require(tenantId, target);
            if (!"FOLDER".equals(parent.getType())) {
                throw ApiException.validation("只能移动到文件夹");
            }
            // 沿父链向上检查，避免把文件夹挂到自己的子孙节点下。
            String cursor = parent.getParentId();
            int guard = 0;
            while (cursor != null && guard++ < 50) {
                if (cursor.equals(kbId)) {
                    throw ApiException.validation("不能移动到自己的子目录");
                }
                cursor = kbRepository.findByIdAndTenantId(cursor, tenantId)
                        .map(KnowledgeBaseEntity::getParentId).orElse(null);
            }
        }
        entity.setParentId(target);
        entity.setUpdatedAt(Instant.now());
        kbRepository.save(entity);
        return toView(entity,
                documentRepository.countByTenantIdAndKbId(tenantId, kbId),
                chunkRepository.countByTenantIdAndKbId(tenantId, kbId));
    }

    /** 标注纠错回流：用人工修正替换分块内容并重建向量。 */
    @Transactional
    public void applyAnnotation(String tenantId, String kbId, String chunkId, String question,
                                String correction) {
        require(tenantId, kbId);
        KbChunkEntity chunk = chunkRepository.findById(chunkId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("分块不存在"));
        if (question != null && !question.isBlank()) {
            chunk.setQuestion(question.strip());
        }
        chunk.setContent(correction);
        chunk.setTokenCount(TokenCounter.estimate(correction));
        chunk.setUpdatedAt(Instant.now());
        chunkRepository.save(chunk);
        reindexChunk(chunk);
    }

    /** 链接入库：抓取网页正文后走同样的训练链路。 */
    public DocumentView ingestLink(String tenantId, String userId, String kbId, String url,
                                   String folderId, List<String> tags) {
        KnowledgeBaseEntity kb = require(tenantId, kbId);
        PageFetcher.Page page = PageFetcher.fetch(url);
        return ingest(tenantId, userId, kb, page.title(), page.text(), "LINK", null, folderId, tags);
    }

    private DocumentView ingest(String tenantId, String userId, KnowledgeBaseEntity kb, String name,
                                String content, String type, String fileId, String folderId,
                                List<String> tags) {
        KbSettings settings = readSettings(kb.getSettings());
        String raw = content.length() > MAX_RAW_CONTENT ? content.substring(0, MAX_RAW_CONTENT) : content;

        KbDocumentEntity document = new KbDocumentEntity();
        document.setId(UUID.randomUUID().toString());
        document.setTenantId(tenantId);
        document.setKbId(kb.getId());
        document.setName(name == null || name.isBlank() ? "未命名文档" : name.strip());
        document.setSourceType(type);
        document.setType(type);
        document.setStatus("PROCESSING");
        document.setCharCount(raw.length());
        document.setChunkCount(0);
        document.setFileId(fileId);
        document.setFolderId(folderId);
        document.setTags(writeTags(tags));
        document.setRawContent(raw);
        Instant now = Instant.now();
        document.setCreatedAt(now);
        document.setUpdatedAt(now);
        documentRepository.save(document);

        try {
            train(tenantId, userId, kb, document, settings);
            document.setStatus("READY");
        } catch (RuntimeException ex) {
            document.setStatus("FAILED");
            document.setErrorMessage(truncate(ex.getMessage(), 1000));
            documentRepository.save(document);
            throw ex;
        }
        documentRepository.save(document);
        return toDocumentView(document);
    }

    /** 对文档重新训练：清空旧分块与向量后按当前配置重跑。 */
    @Transactional
    public DocumentView retrain(String tenantId, String userId, String kbId, String documentId) {
        KnowledgeBaseEntity kb = require(tenantId, kbId);
        KbDocumentEntity document = documentRepository.findByIdAndTenantId(documentId, tenantId)
                .orElseThrow(() -> ApiException.notFound("文档不存在"));
        if (document.getRawContent() == null || document.getRawContent().isBlank()) {
            throw ApiException.validation("该文档没有保存原文，无法重新训练，请重新上传");
        }
        vectorStore.deleteByDocument(tenantId, document.getId());
        chunkRepository.deleteByTenantIdAndDocumentId(tenantId, document.getId());
        document.setStatus("PROCESSING");
        document.setErrorMessage(null);
        document.setChunkCount(0);
        document.setUpdatedAt(Instant.now());
        documentRepository.save(document);
        try {
            train(tenantId, userId, kb, document, readSettings(kb.getSettings()));
            document.setStatus("READY");
        } catch (RuntimeException ex) {
            document.setStatus("FAILED");
            document.setErrorMessage(truncate(ex.getMessage(), 1000));
            documentRepository.save(document);
            throw ex;
        }
        document.setUpdatedAt(Instant.now());
        documentRepository.save(document);
        return toDocumentView(document);
    }

    private void train(String tenantId, String userId, KnowledgeBaseEntity kb, KbDocumentEntity document,
                       KbSettings settings) {
        List<PageChunk> pageChunks = splitPages(document.getRawContent(), settings);
        if (pageChunks.isEmpty()) {
            throw ApiException.validation("内容为空，无法入库");
        }
        List<String> pieces = pageChunks.stream().map(PageChunk::text).toList();

        List<String> questions = "QA".equalsIgnoreCase(settings.trainingMode())
                ? generateQuestions(pieces)
                : List.of();

        // 向量化时把问题拼进正文，让问答对更容易被问句命中
        List<String> embedInputs = new ArrayList<>(pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            String question = questions.size() > i ? questions.get(i) : "";
            embedInputs.add(question.isBlank() ? pieces.get(i) : question + "\n" + pieces.get(i));
        }
        List<float[]> vectors = embeddingModel.embed(embedInputs);

        List<KbChunkEntity> chunks = new ArrayList<>();
        List<VectorRecord> records = new ArrayList<>();
        int totalTokens = 0;
        for (int i = 0; i < pieces.size(); i++) {
            String chunkContent = pieces.get(i);
            int tokens = TokenCounter.estimate(chunkContent);
            totalTokens += tokens;

            KbChunkEntity chunk = new KbChunkEntity();
            chunk.setId(UUID.randomUUID().toString());
            chunk.setTenantId(tenantId);
            chunk.setKbId(kb.getId());
            chunk.setDocumentId(document.getId());
            chunk.setSeq(i);
            chunk.setContent(chunkContent);
            chunk.setQuestion(questions.size() > i ? questions.get(i) : null);
            chunk.setTokenCount(tokens);
            chunk.setEnabled(true);
            chunk.setPageNo(pageChunks.get(i).pageNo());
            chunk.setCreatedAt(Instant.now());
            chunk.setUpdatedAt(Instant.now());
            chunks.add(chunk);
            records.add(new VectorRecord(chunk.getId(), tenantId, kb.getId(), document.getId(), vectors.get(i)));
        }

        vectorStore.upsert(records);
        chunkRepository.saveAll(chunks);

        document.setChunkCount(chunks.size());
        document.setStatus("READY");
        document.setUpdatedAt(Instant.now());

        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("EMBEDDING");
        usage.setModel(embeddingModel.name());
        usage.setPromptTokens(totalTokens);
        usage.setCompletionTokens(0);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);
    }

    private record PageChunk(Integer pageNo, String text) {
    }

    private static final Pattern PAGE_MARKER = Pattern.compile("<!--page:(\\d+)-->");

    /**
     * 分页切分：PDF 入库时正文带页码标记，按页切块以便引用能精确到页码。
     * 非分页内容退化为普通切分，页码为空。
     */
    private List<PageChunk> splitPages(String content, KbSettings settings) {
        List<PageChunk> result = new ArrayList<>();
        Matcher matcher = PAGE_MARKER.matcher(content == null ? "" : content);
        if (!matcher.find()) {
            for (String piece : split(content, settings)) {
                result.add(new PageChunk(null, piece));
            }
            return result;
        }
        matcher.reset();
        Integer currentPage = null;
        int last = 0;
        while (matcher.find()) {
            addPageSegments(result, currentPage, content.substring(last, matcher.start()), settings);
            currentPage = Integer.parseInt(matcher.group(1));
            last = matcher.end();
        }
        addPageSegments(result, currentPage, content.substring(last), settings);
        return result;
    }

    private void addPageSegments(List<PageChunk> target, Integer pageNo, String text, KbSettings settings) {
        if (text == null || text.isBlank()) {
            return;
        }
        for (String piece : split(text, settings)) {
            target.add(new PageChunk(pageNo, piece));
        }
    }

    /** 分块策略：按大小、按段落、按字符、AI 语义合并。 */
    private List<String> split(String content, KbSettings settings) {
        int chunkSize = settings.chunkSize() == null ? 600 : Math.max(100, settings.chunkSize());
        int overlap = settings.overlap() == null ? 80 : Math.max(0, settings.overlap());
        String mode = settings.chunkMode() == null ? "SIZE" : settings.chunkMode().toUpperCase();
        String delimiter = settings.delimiter() == null || settings.delimiter().isBlank()
                ? "\n\n" : settings.delimiter();

        List<String> base = switch (mode) {
            case "CHAR" -> splitByChar(content, chunkSize);
            case "PARAGRAPH" -> splitByParagraph(content, delimiter, chunkSize);
            case "AI" -> splitByAi(content, chunkSize);
            default -> textChunker.split(content);
        };
        if (base.isEmpty()) {
            return base;
        }
        List<String> merged = new ArrayList<>();
        for (String piece : base) {
            String trimmed = piece.strip();
            if (!trimmed.isEmpty()) {
                merged.add(trimmed);
            }
        }
        if (overlap > 0 && merged.size() > 1 && "SIZE".equals(mode)) {
            // 固定长度模式才做重叠，其他模式按语义边界切分，重叠会破坏结构
            return merged;
        }
        return merged;
    }

    private static List<String> splitByChar(String content, int chunkSize) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < content.length(); i += chunkSize) {
            result.add(content.substring(i, Math.min(content.length(), i + chunkSize)));
        }
        return result;
    }

    private static List<String> splitByParagraph(String content, String delimiter, int chunkSize) {
        String[] parts = content.split(Pattern.quote(delimiter));
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String part : parts) {
            String piece = part.strip();
            if (piece.isEmpty()) {
                continue;
            }
            if (current.length() > 0 && current.length() + piece.length() > chunkSize) {
                result.add(current.toString());
                current.setLength(0);
            }
            if (piece.length() > chunkSize) {
                // 单段过长时按句子再切
                for (String sentence : piece.split("(?<=[。！？!?\\.\\n])")) {
                    if (current.length() + sentence.length() > chunkSize && current.length() > 0) {
                        result.add(current.toString());
                        current.setLength(0);
                    }
                    current.append(sentence);
                }
            } else {
                if (current.length() > 0) {
                    current.append('\n');
                }
                current.append(piece);
            }
        }
        if (current.length() > 0) {
            result.add(current.toString());
        }
        return result;
    }

    /**
     * AI 分块：先按段落粗切，再让模型把语义连续的段落合并。
     * 模型输出不可解析时自动回退为段落分块，避免训练失败。
     */
    private List<String> splitByAi(String content, int chunkSize) {
        List<String> paragraphs = splitByParagraph(content, "\n\n", chunkSize);
        if (paragraphs.size() <= 1) {
            return paragraphs;
        }
        int batch = 40;
        List<String> result = new ArrayList<>();
        for (int from = 0; from < paragraphs.size(); from += batch) {
            List<String> slice = paragraphs.subList(from, Math.min(paragraphs.size(), from + batch));
            StringBuilder prompt = new StringBuilder("下面是一组编号段落，请把语义连续的段落合并成知识块。\n");
            prompt.append("输出 JSON 数组，每个元素是一组段落编号，例如 [[0,1],[2],[3,4]]。只输出 JSON。\n\n");
            for (int i = 0; i < slice.size(); i++) {
                prompt.append(i).append(". ").append(truncate(slice.get(i), 300)).append('\n');
            }
            String answer = complete("你是知识库分块助手，只输出 JSON 数组。", prompt.toString());
            List<List<Integer>> groups = parseGroups(answer);
            if (groups.isEmpty()) {
                result.addAll(slice);
                continue;
            }
            for (List<Integer> group : groups) {
                StringBuilder merged = new StringBuilder();
                for (Integer index : group) {
                    if (index == null || index < 0 || index >= slice.size()) {
                        continue;
                    }
                    if (merged.length() > 0) {
                        merged.append("\n\n");
                    }
                    merged.append(slice.get(index));
                }
                if (merged.length() > 0) {
                    result.add(merged.toString());
                }
            }
        }
        return result;
    }

    private List<List<Integer>> parseGroups(String answer) {
        if (answer == null) {
            return List.of();
        }
        Matcher matcher = JSON_ARRAY.matcher(answer);
        if (!matcher.find()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(matcher.group(), new TypeReference<List<List<Integer>>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> generateQuestions(List<String> pieces) {
        List<String> questions = new ArrayList<>(pieces.size());
        for (String piece : pieces) {
            String prompt = "请为下面的知识片段生成一个用户最可能提出的问题，只输出问题本身，不超过 30 字。\n\n"
                    + truncate(piece, 800);
            String question = complete("你是知识库问题生成助手。", prompt).strip();
            questions.add(truncate(question, 120));
        }
        return questions;
    }

    private String complete(String system, String prompt) {
        List<ModelMessage> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) {
            messages.add(ModelMessage.system(system));
        }
        messages.add(ModelMessage.user(prompt));
        StringBuilder answer = new StringBuilder();
        chatModel.stream(messages, answer::append);
        return answer.toString();
    }

    @Transactional(readOnly = true)
    public List<DocumentView> listDocuments(String tenantId, String kbId) {
        require(tenantId, kbId);
        return documentRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(tenantId, kbId).stream()
                .map(KbService::toDocumentView)
                .toList();
    }

    @Transactional
    public void deleteDocument(String tenantId, String kbId, String documentId) {
        require(tenantId, kbId);
        KbDocumentEntity document = documentRepository.findByIdAndTenantId(documentId, tenantId)
                .orElseThrow(() -> ApiException.notFound("文档不存在"));
        vectorStore.deleteByDocument(tenantId, documentId);
        chunkRepository.deleteByTenantIdAndDocumentId(tenantId, documentId);
        documentRepository.delete(document);
    }

    @Transactional(readOnly = true)
    public List<ChunkView> listChunks(String tenantId, String kbId, String documentId) {
        require(tenantId, kbId);
        return chunkRepository.findByTenantIdAndDocumentIdOrderBySeqAsc(tenantId, documentId).stream()
                .map(KbService::toChunkView)
                .toList();
    }

    @Transactional
    public ChunkView updateChunk(String tenantId, String kbId, String chunkId, UpdateChunkRequest request) {
        require(tenantId, kbId);
        KbChunkEntity chunk = chunkRepository.findById(chunkId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("分块不存在"));
        boolean contentChanged = false;
        if (request.content() != null && !request.content().isBlank()) {
            chunk.setContent(request.content());
            chunk.setTokenCount(TokenCounter.estimate(request.content()));
            contentChanged = true;
        }
        if (request.question() != null) {
            chunk.setQuestion(request.question().isBlank() ? null : request.question());
            contentChanged = true;
        }
        if (request.enabled() != null) {
            chunk.setEnabled(request.enabled());
        }
        chunk.setUpdatedAt(Instant.now());
        chunkRepository.save(chunk);
        if (contentChanged || !chunk.isEnabled()) {
            reindexChunk(chunk);
        }
        return toChunkView(chunk);
    }

    @Transactional
    public ChunkView addChunk(String tenantId, String kbId, String documentId, CreateChunkRequest request) {
        require(tenantId, kbId);
        KbDocumentEntity document = documentRepository.findByIdAndTenantId(documentId, tenantId)
                .orElseThrow(() -> ApiException.notFound("文档不存在"));
        List<KbChunkEntity> existing =
                chunkRepository.findByTenantIdAndDocumentIdOrderBySeqAsc(tenantId, documentId);
        int seq = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getSeq() + 1;

        KbChunkEntity chunk = new KbChunkEntity();
        chunk.setId(UUID.randomUUID().toString());
        chunk.setTenantId(tenantId);
        chunk.setKbId(kbId);
        chunk.setDocumentId(documentId);
        chunk.setSeq(seq);
        chunk.setContent(request.content());
        chunk.setQuestion(request.question());
        chunk.setTokenCount(TokenCounter.estimate(request.content()));
        chunk.setEnabled(true);
        chunk.setCreatedAt(Instant.now());
        chunk.setUpdatedAt(Instant.now());
        chunkRepository.save(chunk);
        reindexChunk(chunk);

        document.setChunkCount(existing.size() + 1);
        document.setUpdatedAt(Instant.now());
        documentRepository.save(document);
        return toChunkView(chunk);
    }

    /** 单条分块的向量重算：内容变更后必须同步向量，否则检索结果与正文不一致。 */
    private void reindexChunk(KbChunkEntity chunk) {
        if (!chunk.isEnabled()) {
            vectorStore.deleteByDocument(chunk.getTenantId(), chunk.getDocumentId());
            // 重新写入同文档其他分块，保证停用的分块不再被召回
            List<KbChunkEntity> siblings =
                    chunkRepository.findByTenantIdAndDocumentIdOrderBySeqAsc(chunk.getTenantId(),
                            chunk.getDocumentId());
            List<KbChunkEntity> enabled = siblings.stream().filter(KbChunkEntity::isEnabled).toList();
            if (enabled.isEmpty()) {
                return;
            }
            List<float[]> vectors = embeddingModel.embed(
                    enabled.stream().map(KbService::embedText).toList());
            List<VectorRecord> records = new ArrayList<>();
            for (int i = 0; i < enabled.size(); i++) {
                KbChunkEntity item = enabled.get(i);
                records.add(new VectorRecord(item.getId(), item.getTenantId(), item.getKbId(),
                        item.getDocumentId(), vectors.get(i)));
            }
            vectorStore.upsert(records);
            return;
        }
        float[] vector = embeddingModel.embed(List.of(embedText(chunk))).get(0);
        vectorStore.upsert(List.of(new VectorRecord(chunk.getId(), chunk.getTenantId(), chunk.getKbId(),
                chunk.getDocumentId(), vector)));
    }

    @Transactional
    public void deleteChunk(String tenantId, String kbId, String chunkId) {
        require(tenantId, kbId);
        KbChunkEntity chunk = chunkRepository.findById(chunkId)
                .filter(item -> item.getTenantId().equals(tenantId) && item.getKbId().equals(kbId))
                .orElseThrow(() -> ApiException.notFound("分块不存在"));
        chunkRepository.delete(chunk);
        vectorStore.deleteByDocument(tenantId, chunk.getDocumentId());
        List<KbChunkEntity> remain =
                chunkRepository.findByTenantIdAndDocumentIdOrderBySeqAsc(tenantId, chunk.getDocumentId());
        List<KbChunkEntity> enabled = remain.stream().filter(KbChunkEntity::isEnabled).toList();
        if (!enabled.isEmpty()) {
            List<float[]> vectors = embeddingModel.embed(enabled.stream().map(KbService::embedText).toList());
            List<VectorRecord> records = new ArrayList<>();
            for (int i = 0; i < enabled.size(); i++) {
                KbChunkEntity item = enabled.get(i);
                records.add(new VectorRecord(item.getId(), item.getTenantId(), item.getKbId(),
                        item.getDocumentId(), vectors.get(i)));
            }
            vectorStore.upsert(records);
        }
        documentRepository.findByIdAndTenantId(chunk.getDocumentId(), tenantId).ifPresent(document -> {
            document.setChunkCount(remain.size());
            document.setUpdatedAt(Instant.now());
            documentRepository.save(document);
        });
    }

    private static String embedText(KbChunkEntity chunk) {
        return chunk.getQuestion() == null || chunk.getQuestion().isBlank()
                ? chunk.getContent()
                : chunk.getQuestion() + "\n" + chunk.getContent();
    }

    private KbSettings mergeSettings(KbSettings current, KbSettings incoming) {
        KbSettings base = current == null ? defaultSettings() : current;
        if (incoming == null) {
            return base;
        }
        return new KbSettings(
                incoming.chunkMode() == null ? base.chunkMode() : incoming.chunkMode(),
                incoming.chunkSize() == null ? base.chunkSize() : incoming.chunkSize(),
                incoming.delimiter() == null ? base.delimiter() : incoming.delimiter(),
                incoming.overlap() == null ? base.overlap() : incoming.overlap(),
                incoming.trainingMode() == null ? base.trainingMode() : incoming.trainingMode(),
                incoming.searchMode() == null ? base.searchMode() : incoming.searchMode(),
                incoming.topK() == null ? base.topK() : incoming.topK(),
                incoming.similarity() == null ? base.similarity() : incoming.similarity(),
                incoming.rerank() == null ? base.rerank() : incoming.rerank(),
                incoming.queryExtension() == null ? base.queryExtension() : incoming.queryExtension());
    }

    private static KbSettings defaultSettings() {
        return new KbSettings("SIZE", 600, "\n\n", 80, "CHUNK", "HYBRID", 5, 0.2, false, false);
    }

    private KbSettings readSettings(String json) {
        if (json == null || json.isBlank()) {
            return defaultSettings();
        }
        try {
            KbSettings parsed = objectMapper.readValue(json, KbSettings.class);
            return mergeSettings(defaultSettings(), parsed);
        } catch (Exception ex) {
            return defaultSettings();
        }
    }

    private String writeSettings(KbSettings settings) {
        try {
            return objectMapper.writeValueAsString(settings);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private String writeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(tags.stream().filter(tag -> !tag.isBlank()).toList());
        } catch (Exception ex) {
            return null;
        }
    }

    static List<String> readTags(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return new ObjectMapper().readValue(json, new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) {
            return "DATASET";
        }
        String value = type.strip().toUpperCase();
        return "FOLDER".equals(value) ? "FOLDER" : "DATASET";
    }

    private KbView toView(KnowledgeBaseEntity entity, long documents, long chunks) {
        return new KbView(entity.getId(), entity.getName(), entity.getDescription(),
                entity.getType(), entity.getParentId(), documents, chunks,
                readSettings(entity.getSettings()), readTags(entity.getTags()),
                entity.getCreatedAt(), entity.getUpdatedAt() == null
                ? entity.getCreatedAt() : entity.getUpdatedAt());
    }

    private static DocumentView toDocumentView(KbDocumentEntity document) {
        return new DocumentView(document.getId(), document.getName(), document.getStatus(),
                document.getChunkCount(), document.getSourceType(), document.getFileId(),
                document.getType(), document.getFolderId(), readTags(document.getTags()),
                document.getErrorMessage(), document.getCreatedAt(),
                document.getUpdatedAt() == null ? document.getCreatedAt() : document.getUpdatedAt());
    }

    private static ChunkView toChunkView(KbChunkEntity chunk) {
        return new ChunkView(chunk.getId(), chunk.getDocumentId(), chunk.getSeq(), chunk.getContent(),
                chunk.getQuestion(), chunk.getTokenCount(), chunk.isEnabled(), chunk.getPageNo(),
                chunk.getCreatedAt());
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
