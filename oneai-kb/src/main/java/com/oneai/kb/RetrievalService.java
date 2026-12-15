package com.oneai.kb;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.oneai.ai.ChatModel;
import com.oneai.ai.EmbeddingModel;
import com.oneai.ai.ModelMessage;
import com.oneai.contract.kb.KbDtos.KbSettings;
import com.oneai.contract.kb.KbDtos.SearchHit;
import com.oneai.contract.kb.KbDtos.SearchRequest;
import com.oneai.contract.kb.KbDtos.SearchResponse;
import com.oneai.dal.entity.KbChunkEntity;
import com.oneai.dal.entity.KbDocumentEntity;
import com.oneai.dal.repo.KbChunkRepository;
import com.oneai.dal.repo.KbDocumentRepository;
import com.oneai.kb.vector.VectorMatch;
import com.oneai.kb.vector.VectorStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 检索服务：向量召回 + 关键词召回 -> RRF 融合 -> 可选模型重排。
 *
 * <p>混合检索比单一向量检索更能命中「型号、编号、专有名词」这类精确词，
 * 因此在准确度优先的场景下默认走 HYBRID。
 */
@Service
public class RetrievalService {

    private static final int CANDIDATE_MULTIPLIER = 3;
    private static final int MAX_KEYWORD_SCAN = 3000;
    private static final int RRF_K = 60;
    private static final int RERANK_LIMIT = 12;
    private static final Pattern JSON_ARRAY = Pattern.compile("\\[[\\s\\S]*]");
    private static final Pattern LATIN_WORD = Pattern.compile("[A-Za-z0-9_]{2,}");

    private final EmbeddingModel embeddingModel;
    private final ChatModel chatModel;
    private final VectorStore vectorStore;
    private final KbChunkRepository chunkRepository;
    private final KbDocumentRepository documentRepository;
    private final ObjectMapper objectMapper;

    public RetrievalService(EmbeddingModel embeddingModel, ChatModel chatModel, VectorStore vectorStore,
                            KbChunkRepository chunkRepository, KbDocumentRepository documentRepository,
                            ObjectMapper objectMapper) {
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.vectorStore = vectorStore;
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
        this.objectMapper = objectMapper;
    }

    /** 兼容旧调用：默认走向量检索。 */
    public List<SearchHit> search(String tenantId, List<String> kbIds, String query, int topK) {
        return search(tenantId, kbIds, query, topK, "VECTOR", 0.0, false, false, List.of()).hits();
    }

    public SearchResponse search(String tenantId, List<String> kbIds, SearchRequest request,
                                 KbSettings settings) {
        String mode = resolveMode(request.mode(), settings);
        int topK = request.topK() != null ? request.topK() : (settings.topK() == null ? 5 : settings.topK());
        double similarity = request.similarity() != null ? request.similarity()
                : (settings.similarity() == null ? 0.0 : settings.similarity());
        boolean rerank = request.rerank() != null ? request.rerank()
                : Boolean.TRUE.equals(settings.rerank());
        boolean expand = request.queryExtension() != null ? request.queryExtension()
                : Boolean.TRUE.equals(settings.queryExtension());
        List<String> tags = request.tags() == null ? List.of() : request.tags();
        return search(tenantId, kbIds, request.query(), topK, mode, similarity, rerank, expand, tags);
    }

    public SearchResponse search(String tenantId, List<String> kbIds, String query, int topK, String mode,
                                 double similarity, boolean rerank, boolean expand, List<String> tags) {
        long begin = System.currentTimeMillis();
        if (kbIds == null || kbIds.isEmpty() || query == null || query.isBlank()) {
            return new SearchResponse(List.of(), mode, 0);
        }

        List<String> queries = new ArrayList<>();
        queries.add(query);
        if (expand) {
            queries.addAll(expandQuery(query));
        }

        Map<String, Double> fused = new LinkedHashMap<>();
        Map<String, KbChunkEntity> chunkById = new HashMap<>();
        Map<String, String> documentNames = new HashMap<>();

        for (String current : queries) {
            if ("VECTOR".equals(mode) || "HYBRID".equals(mode)) {
                fuseVector(tenantId, kbIds, current, topK, similarity, fused, chunkById, documentNames);
            }
            if ("KEYWORD".equals(mode) || "HYBRID".equals(mode)) {
                fuseKeyword(tenantId, kbIds, current, topK, fused, chunkById, documentNames);
            }
        }

        List<SearchHit> hits = new ArrayList<>();
        for (Map.Entry<String, Double> entry : fused.entrySet()) {
            KbChunkEntity chunk = chunkById.get(entry.getKey());
            if (chunk == null) {
                continue;
            }
            hits.add(new SearchHit(chunk.getId(), chunk.getDocumentId(),
                    documentNames.getOrDefault(chunk.getDocumentId(), "未知文档"),
                    chunk.getContent(), chunk.getQuestion(), entry.getValue(), mode, chunk.getPageNo()));
        }
        hits.sort((a, b) -> Double.compare(b.score(), a.score()));

        if (!tags.isEmpty()) {
            Set<String> allowed = documentsWithTags(tenantId, kbIds, tags);
            hits = hits.stream().filter(hit -> allowed.contains(hit.documentId())).toList();
        }
        if (hits.size() > topK * CANDIDATE_MULTIPLIER) {
            hits = new ArrayList<>(hits.subList(0, topK * CANDIDATE_MULTIPLIER));
        }
        if (rerank && hits.size() > 1) {
            hits = rerank(query, hits);
        }
        if (hits.size() > topK) {
            hits = new ArrayList<>(hits.subList(0, topK));
        }
        return new SearchResponse(hits, mode, System.currentTimeMillis() - begin);
    }

    private void fuseVector(String tenantId, List<String> kbIds, String query, int topK, double similarity,
                            Map<String, Double> fused, Map<String, KbChunkEntity> chunkById,
                            Map<String, String> documentNames) {
        float[] vector = embeddingModel.embedQuery(query);
        List<VectorMatch> matches = vectorStore.search(tenantId, kbIds, vector, topK * CANDIDATE_MULTIPLIER);
        int rank = 0;
        List<String> ids = new ArrayList<>();
        Map<String, Double> rawScores = new HashMap<>();
        for (VectorMatch match : matches) {
            if (match.score() < similarity) {
                continue;
            }
            ids.add(match.chunkId());
            rawScores.put(match.chunkId(), match.score());
            rank++;
        }
        if (ids.isEmpty()) {
            return;
        }
        loadChunks(tenantId, ids, chunkById, documentNames);
        int position = 0;
        for (String id : ids) {
            if (!chunkById.containsKey(id)) {
                continue;
            }
            position++;
            double contribution = 1.0 / (RRF_K + position);
            fused.merge(id, contribution, Double::sum);
        }
    }

    private void fuseKeyword(String tenantId, List<String> kbIds, String query, int topK,
                             Map<String, Double> fused, Map<String, KbChunkEntity> chunkById,
                             Map<String, String> documentNames) {
        List<String> terms = terms(query);
        if (terms.isEmpty()) {
            return;
        }
        List<ScoredChunk> scored = new ArrayList<>();
        int scanned = 0;
        for (String kbId : kbIds) {
            List<KbChunkEntity> chunks =
                    chunkRepository.findByTenantIdAndKbIdOrderBySeqAsc(tenantId, kbId);
            for (KbChunkEntity chunk : chunks) {
                if (!chunk.isEnabled()) {
                    continue;
                }
                if (++scanned > MAX_KEYWORD_SCAN) {
                    break;
                }
                double score = keywordScore(query, terms, chunk);
                if (score > 0) {
                    scored.add(new ScoredChunk(chunk, score));
                }
            }
        }
        scored.sort((a, b) -> Double.compare(b.score(), a.score()));
        int position = 0;
        for (ScoredChunk item : scored) {
            if (position++ >= topK * CANDIDATE_MULTIPLIER) {
                break;
            }
            chunkById.putIfAbsent(item.chunk().getId(), item.chunk());
            documentNames.computeIfAbsent(item.chunk().getDocumentId(),
                    id -> documentRepository.findById(id).map(KbDocumentEntity::getName).orElse("未知文档"));
            fused.merge(item.chunk().getId(), 1.0 / (RRF_K + position), Double::sum);
        }
    }

    private record ScoredChunk(KbChunkEntity chunk, double score) {
    }

    /** 关键词打分：整句命中给满分，否则按词项覆盖率计分，并做长度惩罚。 */
    private static double keywordScore(String query, List<String> terms, KbChunkEntity chunk) {
        String content = chunk.getContent() == null ? "" : chunk.getContent();
        String question = chunk.getQuestion() == null ? "" : chunk.getQuestion();
        String haystack = question + "\n" + content;
        if (haystack.contains(query.strip())) {
            return 1.0;
        }
        int hit = 0;
        for (String term : terms) {
            if (haystack.contains(term)) {
                hit++;
            }
        }
        if (hit == 0) {
            return 0;
        }
        double coverage = (double) hit / terms.size();
        double lengthPenalty = Math.min(1.0, 400.0 / Math.max(200, content.length()));
        return coverage * 0.7 + lengthPenalty * 0.1;
    }

    private static List<String> terms(String query) {
        Set<String> result = new LinkedHashSet<>();
        Matcher matcher = LATIN_WORD.matcher(query);
        while (matcher.find()) {
            result.add(matcher.group().toLowerCase());
        }
        String chinese = query.replaceAll("[^\\u4e00-\\u9fa5]", "");
        for (int i = 0; i + 1 < chinese.length(); i++) {
            result.add(chinese.substring(i, i + 2));
        }
        return result.stream().limit(24).toList();
    }

    private void loadChunks(String tenantId, List<String> ids, Map<String, KbChunkEntity> chunkById,
                            Map<String, String> documentNames) {
        List<KbChunkEntity> chunks = chunkRepository.findByTenantIdAndIdIn(tenantId, ids);
        for (KbChunkEntity chunk : chunks) {
            if (!chunk.isEnabled()) {
                continue;
            }
            chunkById.putIfAbsent(chunk.getId(), chunk);
            documentNames.computeIfAbsent(chunk.getDocumentId(),
                    id -> documentRepository.findById(id).map(KbDocumentEntity::getName).orElse("未知文档"));
        }
    }

    private Set<String> documentsWithTags(String tenantId, List<String> kbIds, List<String> tags) {
        Set<String> allowed = new LinkedHashSet<>();
        for (String kbId : kbIds) {
            for (KbDocumentEntity document : documentRepository.findByTenantIdAndKbIdOrderByCreatedAtDesc(
                    tenantId, kbId)) {
                List<String> documentTags = KbService.readTags(document.getTags());
                if (documentTags.stream().anyMatch(tags::contains)) {
                    allowed.add(document.getId());
                }
            }
        }
        return allowed;
    }

    private List<String> expandQuery(String query) {
        try {
            String answer = complete("你是检索优化助手。",
                    "请把下面的问题改写成两条更利于检索的短句，每行一条，不要编号：\n" + query);
            List<String> result = new ArrayList<>();
            for (String line : answer.split("\\R")) {
                String cleaned = line.replaceAll("^[0-9.、\\-\\s]+", "").strip();
                if (!cleaned.isBlank() && cleaned.length() <= 60) {
                    result.add(cleaned);
                }
            }
            return result.stream().limit(2).toList();
        } catch (Exception ex) {
            return List.of();
        }
    }

    /**
     * 模型重排：把候选编号后交给模型打分排序。
     * 模型输出不可解析时保留 RRF 顺序，不影响可用性。
     */
    private List<SearchHit> rerank(String query, List<SearchHit> hits) {
        List<SearchHit> candidates = hits.size() > RERANK_LIMIT ? hits.subList(0, RERANK_LIMIT) : hits;
        StringBuilder prompt = new StringBuilder("问题：").append(query).append("\n\n候选片段：\n");
        for (int i = 0; i < candidates.size(); i++) {
            prompt.append(i).append(". ")
                    .append(truncate(candidates.get(i).content(), 200).replaceAll("\\s+", " "))
                    .append('\n');
        }
        prompt.append("\n请按与问题的相关度从高到低排序，只输出编号的 JSON 数组，例如 [2,0,1]。");
        try {
            String answer = complete("你是检索结果重排器，只输出 JSON 数组。", prompt.toString());
            Matcher matcher = JSON_ARRAY.matcher(answer);
            if (!matcher.find()) {
                return hits;
            }
            List<Integer> order = objectMapper.readValue(matcher.group(),
                    new TypeReference<List<Integer>>() {
                    });
            List<SearchHit> ranked = new ArrayList<>();
            Set<Integer> used = new LinkedHashSet<>();
            for (Integer index : order) {
                if (index != null && index >= 0 && index < candidates.size() && used.add(index)) {
                    ranked.add(candidates.get(index));
                }
            }
            for (int i = 0; i < candidates.size(); i++) {
                if (!used.contains(i)) {
                    ranked.add(candidates.get(i));
                }
            }
            // 重排保留其余候选，避免召回数量变少
            for (int i = candidates.size(); i < hits.size(); i++) {
                ranked.add(hits.get(i));
            }
            return ranked;
        } catch (Exception ex) {
            return hits;
        }
    }

    private String complete(String system, String prompt) {
        List<ModelMessage> messages = new ArrayList<>();
        messages.add(ModelMessage.system(system));
        messages.add(ModelMessage.user(prompt));
        StringBuilder answer = new StringBuilder();
        chatModel.stream(messages, answer::append);
        return answer.toString();
    }

    private static String resolveMode(String requestMode, KbSettings settings) {
        String mode = requestMode != null && !requestMode.isBlank() ? requestMode
                : (settings.searchMode() == null ? "HYBRID" : settings.searchMode());
        String upper = mode.strip().toUpperCase();
        return switch (upper) {
            case "VECTOR", "KEYWORD", "HYBRID" -> upper;
            default -> "HYBRID";
        };
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
