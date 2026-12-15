package com.oneai.chat;

import com.oneai.ai.ChatModel;
import com.oneai.ai.ModelMessage;
import com.oneai.ai.TokenCounter;
import com.oneai.common.error.ApiException;
import com.oneai.contract.chat.ChatDtos.ChatRequest;
import com.oneai.contract.chat.ChatDtos.Citation;
import com.oneai.contract.chat.ChatDtos.MessageView;
import com.oneai.contract.chat.ChatDtos.SessionView;
import com.oneai.dal.entity.ChatMessageEntity;
import com.oneai.dal.entity.ChatSessionEntity;
import com.oneai.dal.entity.UsageRecordEntity;
import com.oneai.dal.repo.ChatMessageRepository;
import com.oneai.dal.repo.ChatSessionRepository;
import com.oneai.dal.repo.UsageRecordRepository;
import com.oneai.kb.RetrievalService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对话应用服务：检索增强 + 流式生成 + 会话持久化。
 */
@Service
public class ChatService {

    private static final int HISTORY_LIMIT = 10;
    private static final int DEFAULT_TOP_K = 5;

    private static final String SYSTEM_PROMPT = """
            你是 oneAI 的知识库助手。
            回答要求：
            1. 优先依据提供的资料作答，并保持事实一致；
            2. 资料不足时明确说明缺少什么信息，不要编造；
            3. 使用与用户相同的语言，回答简洁、结构清晰。
            """;

    private final ChatModel chatModel;
    private final RetrievalService retrievalService;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final UsageRecordRepository usageRepository;
    private final ChatLogService chatLogService;

    public ChatService(ChatModel chatModel, RetrievalService retrievalService,
                       ChatSessionRepository sessionRepository, ChatMessageRepository messageRepository,
                       UsageRecordRepository usageRepository, ChatLogService chatLogService) {
        this.chatModel = chatModel;
        this.retrievalService = retrievalService;
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.usageRepository = usageRepository;
        this.chatLogService = chatLogService;
    }

    @Transactional
    public SessionView createSession(String tenantId, String userId, String title) {
        ChatSessionEntity session = new ChatSessionEntity();
        session.setId(UUID.randomUUID().toString());
        session.setTenantId(tenantId);
        session.setUserId(userId);
        session.setTitle(title == null || title.isBlank() ? "新会话" : title.strip());
        Instant now = Instant.now();
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessionRepository.save(session);
        return toView(session);
    }

    @Transactional(readOnly = true)
    public List<SessionView> listSessions(String tenantId, String userId) {
        return sessionRepository.findByTenantIdAndUserIdOrderByUpdatedAtDesc(tenantId, userId).stream()
                .map(ChatService::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MessageView> listMessages(String tenantId, String userId, String sessionId) {
        requireSession(tenantId, userId, sessionId);
        return messageRepository.findByTenantIdAndSessionIdOrderByCreatedAtAsc(tenantId, sessionId).stream()
                .map(message -> new MessageView(message.getId(), message.getRole(), message.getContent(),
                        message.getCreatedAt()))
                .toList();
    }

    /**
     * 检索并组装上下文，同时持久化用户消息。
     */
    @Transactional
    public ChatPreparation prepare(String tenantId, String userId, ChatRequest request) {
        ChatSessionEntity session = requireSession(tenantId, userId, request.sessionId());

        List<Citation> citations = new ArrayList<>();
        String context = buildContext(tenantId, request, citations);

        List<ModelMessage> messages = new ArrayList<>();
        messages.add(ModelMessage.system(SYSTEM_PROMPT));
        if (!context.isEmpty()) {
            messages.add(ModelMessage.system("参考资料：\n" + context));
        }
        List<ChatMessageEntity> history =
                messageRepository.findByTenantIdAndSessionIdOrderByCreatedAtAsc(tenantId, session.getId());
        int from = Math.max(0, history.size() - HISTORY_LIMIT);
        for (int i = from; i < history.size(); i++) {
            ChatMessageEntity item = history.get(i);
            messages.add(new ModelMessage(item.getRole(), item.getContent()));
        }
        messages.add(ModelMessage.user(request.message()));

        ChatMessageEntity userMessage = new ChatMessageEntity();
        userMessage.setId(UUID.randomUUID().toString());
        userMessage.setTenantId(tenantId);
        userMessage.setSessionId(session.getId());
        userMessage.setRole("user");
        userMessage.setContent(request.message());
        userMessage.setCreatedAt(Instant.now());
        messageRepository.save(userMessage);

        session.setUpdatedAt(Instant.now());
        sessionRepository.save(session);

        int promptTokens = messages.stream().mapToInt(m -> TokenCounter.estimate(m.content())).sum();
        return new ChatPreparation(citations, messages, session.getId(), userMessage.getId(), promptTokens,
                request.message());
    }

    /**
     * 执行流式生成，落库助手消息与用量，返回完整回答。
     *
     * <p>刻意不加事务：模型流式输出可能持续较久，不能在生成期间占用数据库事务。
     */
    public String streamAnswer(String tenantId, String userId, ChatPreparation preparation,
                               Consumer<String> onDelta) {
        StringBuilder answer = new StringBuilder();
        chatModel.stream(preparation.messages(), delta -> {
            answer.append(delta);
            onDelta.accept(delta);
        });
        String content = answer.toString();

        ChatMessageEntity assistant = new ChatMessageEntity();
        assistant.setId(UUID.randomUUID().toString());
        assistant.setTenantId(tenantId);
        assistant.setSessionId(preparation.sessionId());
        assistant.setRole("assistant");
        assistant.setContent(content);
        assistant.setCreatedAt(Instant.now());
        messageRepository.save(assistant);

        UsageRecordEntity usage = new UsageRecordEntity();
        usage.setId(UUID.randomUUID().toString());
        usage.setTenantId(tenantId);
        usage.setUserId(userId);
        usage.setKind("CHAT");
        usage.setModel(chatModel.name());
        int completionTokens = TokenCounter.estimate(content);
        usage.setPromptTokens(preparation.promptTokens());
        usage.setCompletionTokens(completionTokens);
        usage.setCreatedAt(Instant.now());
        usageRepository.save(usage);

        chatLogService.record(tenantId, null, preparation.sessionId(), null, "KB", userId,
                preparation.question(), content, preparation.promptTokens(), completionTokens);

        return content;
    }

    private String buildContext(String tenantId, ChatRequest request, List<Citation> citations) {
        List<String> kbIds = request.knowledgeBaseIds() == null ? List.of() : request.knowledgeBaseIds();
        if (kbIds.isEmpty()) {
            return "";
        }
        var hits = retrievalService.search(tenantId, kbIds, request.message(), DEFAULT_TOP_K);
        StringBuilder context = new StringBuilder();
        int index = 1;
        for (var hit : hits) {
            citations.add(new Citation(hit.chunkId(), hit.documentId(), hit.documentName(),
                    snippet(hit.content()), hit.score(), hit.pageNo()));
            context.append("[资料").append(index++).append("] 文档《").append(hit.documentName())
                    .append("》：\n").append(hit.content()).append("\n\n");
        }
        return context.toString();
    }

    private ChatSessionEntity requireSession(String tenantId, String userId, String sessionId) {
        return sessionRepository.findByIdAndTenantIdAndUserId(sessionId, tenantId, userId)
                .orElseThrow(() -> ApiException.notFound("会话不存在"));
    }

    private static String snippet(String content) {
        if (content == null) {
            return "";
        }
        return content.length() <= 120 ? content : content.substring(0, 120) + "...";
    }

    private static SessionView toView(ChatSessionEntity session) {
        return new SessionView(session.getId(), session.getTitle(), session.getCreatedAt(),
                session.getUpdatedAt());
    }
}
