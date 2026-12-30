package com.mockinterviewer.assistant;

import com.mockinterviewer.ai.AiAction;
import com.mockinterviewer.ai.PromptTemplates;
import com.mockinterviewer.ai.AiUsageContext;
import com.mockinterviewer.ai.TokenUsage;
import com.mockinterviewer.ai.chat.Chat;
import com.mockinterviewer.ai.chat.ChatProvider;
import com.mockinterviewer.ai.chat.ChatStep;
import com.mockinterviewer.ai.chat.ChatTool;
import com.mockinterviewer.ai.chat.ToolCall;
import com.mockinterviewer.ai.chat.ToolOutcome;
import com.mockinterviewer.assistant.AssistantTools.ToolResult;
import com.mockinterviewer.assistant.WhiteboardDrawing.Invalid;
import com.mockinterviewer.assistant.WhiteboardDrawing.Parsed;
import com.mockinterviewer.assistant.WhiteboardDrawing.Valid;
import com.mockinterviewer.common.AiResponseException;
import com.mockinterviewer.assistant.AssistantTools.ToolContext;
import com.mockinterviewer.candidate.CandidateService;
import com.mockinterviewer.candidate.ResumeUpload;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Nikolai, the in-app assistant: a chat with the configured {@link ChatProvider} that can act through
 * {@link AssistantTools} (the same tools the MCP server exposes). Conversations live in memory, keyed by id, and are
 * append-only: each provider {@link Chat} stores responses as returned (for Claude, thinking blocks included) and
 * replays them unchanged on the next call.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class NikolaiService
{

    public static final int MAX_TOOL_ROUNDS = 8;
    public static final int MAX_CONVERSATIONS = 100;
    public static final Duration CONVERSATION_TTL = Duration.ofHours(6);
    public static final int MAX_WHITEBOARD_CHARS = 20_000;

    /** Nikolai's persona and rules, from {@code prompts/assistant/system.txt}. */
    public static final String SYSTEM = PromptTemplates.text("assistant/system");

    private final ChatProvider chats;
    private final AssistantTools tools;
    private final CandidateService candidates;
    private final WhiteboardDrawing whiteboard;
    private final SequenceDiagramDrawing sequenceDiagrams;
    private final FlowchartDrawing flowcharts;
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();

    /** A link the chat window shows under Nikolai's reply. */
    public record Link(String label, String to)
    {
    }

    /**
     * Nikolai's reply; {@code navigateTo} asks the app to open a page (the room of a newly started interview, or a
     * reference page), and
     * {@code drawings} are the diagrams to draw on the whiteboard page, in order, while he narrates them (empty
     * when he drew nothing).
     */
    public record ChatReply(String conversationId, String reply, List<Link> links, String navigateTo,
            List<String> toolsUsed, List<BoardDrawing> drawings)
    {
    }

    /**
     * One message from the app: the text and optional newly attached resume; {@code viewingInterviewId} is the
     * interview whose page is open, {@code candidateId} the candidate chosen in the app, {@code whiteboardOutline}
     * the whiteboard page's outline while it is open.
     */
    public record ChatRequest(String conversationId, String text, ResumeUpload attachment, Long viewingInterviewId,
            Long candidateId, String whiteboardOutline)
    {
    }

    private static final class Conversation
    {
        private final Chat chat;
        private ResumeUpload resume;

        /** The candidate chosen in the app as Nikolai was last told; a note goes with the message when it changes. */
        private Long candidateId;

        /** Whether the whiteboard page was open at the last message; a note goes with the message when it opens. */
        private boolean boardOpen;
        private Instant lastUsed = Instant.now();

        Conversation(Chat chat)
        {
            this.chat = chat;
        }
    }

    /**
     * Sends the user's message (and optional newly attached resume) and runs the model's tool calls until it replies.
     * A blank or unknown {@code conversationId} starts a new conversation. {@code viewingInterviewId} is the
     * interview whose page the user has open, if any, so "this interview" means something; {@code candidateId} is the
     * candidate chosen in the app, whose interviews and resume the tools use by default.
     */
    public ChatReply chat(ChatRequest request)
    {
        String conversationId = request.conversationId();
        String text = request.text();
        ResumeUpload attachment = request.attachment();
        Long viewingInterviewId = request.viewingInterviewId();
        Long candidateId = request.candidateId();
        evictStale();
        String id = conversationId == null || !conversations.containsKey(conversationId)
                ? UUID.randomUUID().toString() : conversationId;
        Conversation conversation = conversations.computeIfAbsent(id,
                k -> new Conversation(chats.newChat(AiAction.ASSISTANT_CHAT, SYSTEM, toolParams())));

        synchronized (conversation)
        {
            conversation.lastUsed = Instant.now();
            String userText = text == null || text.isBlank() ? "(no message)" : text.strip();
            if (attachment != null)
            {
                conversation.resume = attachment;
                userText += "\n\n[The user attached a resume: " + attachment.fileName()
                        + ". add_candidate and update_candidate_resume use it.]";
            }
            if (candidateId != null && !candidateId.equals(conversation.candidateId))
            {
                var chosen = candidates.find(candidateId);
                if (chosen.isPresent())
                {
                    conversation.candidateId = candidateId;
                    userText += "\n\n[The candidate chosen in the app is " + chosen.get().getName() + " (id "
                            + candidateId + "); tools default to them.]";
                }
            }
            if (viewingInterviewId != null)
            {
                userText += "\n\n[The user has the page of interview " + viewingInterviewId
                        + " open; get_interview reads it.]";
            }
            // The outline itself is sent only when he asks (read_whiteboard): it would otherwise repeat his own
            // drawings in every message and grow the history he re-reads on each call.
            boolean boardOpen = request.whiteboardOutline() != null;
            boolean boardWasOpen = conversation.boardOpen;
            if (boardOpen && !conversation.boardOpen)
            {
                userText += "\n\n[The whiteboard page is open; read_whiteboard shows what is on it.]";
            }
            conversation.boardOpen = boardOpen;
            int rollbackTo = conversation.chat.checkpoint();
            conversation.chat.addUserMessage(userText);

            List<Link> links = new ArrayList<>();
            List<String> used = new ArrayList<>();
            String navigateTo = null;
            List<BoardDrawing> drawings = List.of();
            TokenUsage usage = TokenUsage.NONE;
            try
            {
                for (int round = 0; round < MAX_TOOL_ROUNDS; round++)
                {
                    ChatStep step = AiUsageContext.with(AiUsageContext.Tag.nikolai(id), conversation.chat::send);
                    usage = usage.plus(step.usage());
                    if (step.refused() || !step.wantsTools())
                    {
                        log.info("Nikolai replied after {} model call(s), tools {} ({})", round + 1, used, usage);
                    }
                    if (step.refused())
                    {
                        return new ChatReply(id, "Izvini, my friend, I cannot help with that one. Let us talk "
                                + "about your interviews instead.", links, navigateTo, used, drawings);
                    }
                    if (!step.wantsTools())
                    {
                        return new ChatReply(id, step.text().isEmpty() && drawings.isEmpty() ? "Da, done." : step.text(),
                                links, navigateTo, used, drawings);
                    }

                    // Run every tool call in this response and return all results together.
                    List<ToolOutcome> results = new ArrayList<>();
                    for (ToolCall call : step.toolCalls())
                    {
                        if (WhiteboardDrawing.READ_NAME.equals(call.name()))
                        {
                            used.add(call.name());
                            results.add(new ToolOutcome(call.id(),
                                    WhiteboardDrawing.readResult(request.whiteboardOutline()), false));
                            continue;
                        }
                        Parsed<?> parsed = parseDrawing(call);
                        if (parsed != null)
                        {
                            used.add(call.name());
                            switch (parsed)
                            {
                                case Valid<?> valid ->
                                {
                                    drawings = BoardDrawing.append(drawings, valid.drawing());
                                    results.add(new ToolOutcome(call.id(), "Drawn: " + valid.drawing().stepCount()
                                            + " steps. The user watches the whiteboard build up and hears each "
                                            + "step's 'say' text before your reply. Now reply with at most one "
                                            + "short sentence; don't repeat what you said in the steps.", false));
                                }
                                case Invalid<?> invalid ->
                                        results.add(new ToolOutcome(call.id(), invalid.message(), true));
                            }
                            continue;
                        }
                        // Reference pages are Nikolai's alone (MCP clients have no browser to open them in), so not in AssistantTools.
                        boolean opensReference = ReferencePages.NAME.equals(call.name());
                        ToolResult result = opensReference ? ReferencePages.open(call.arguments())
                                : tools.call(call.name(), call.arguments(),
                                        new ToolContext(conversation.resume, conversation.candidateId));
                        used.add(call.name());
                        if (!result.error() && result.navigateTo() != null)
                        {
                            links.add(new Link(result.linkLabel(), result.navigateTo()));
                            // A started interview's room wins over a reference page opened in the same reply.
                            if ("start_interview".equals(call.name()) || (opensReference && navigateTo == null))
                            {
                                navigateTo = result.navigateTo();
                            }
                        }
                        results.add(new ToolOutcome(call.id(), result.text(), result.error()));
                    }
                    conversation.chat.addToolResults(results);
                }
                throw new AiResponseException("Nikolai got stuck in a loop of actions. Please try again.");
            }
            catch (RuntimeException e)
            {
                // Keep the history valid (and append-only from the model's point of view) by dropping this turn.
                conversation.chat.rollback(rollbackTo);
                conversation.boardOpen = boardWasOpen; // the note went with the dropped message
                throw e;
            }
        }
    }

    /** The app's actions as the tools Nikolai's chat may call. */
    private List<ChatTool> toolParams()
    {
        List<ChatTool> params = new ArrayList<>(tools.definitions().stream()
                .map(def -> new ChatTool(def.name(), def.description(), def.inputSchema()))
                .toList());
        params.add(whiteboard.tool());
        params.add(sequenceDiagrams.tool());
        params.add(flowcharts.tool());
        params.add(whiteboard.readTool());
        params.add(ReferencePages.tool());
        return params;
    }

    /** A drawing tool's call as a drawing (or what is wrong with it), or null for any other tool. */
    private Parsed<?> parseDrawing(ToolCall call)
    {
        return switch (call.name())
        {
            case WhiteboardDrawing.NAME -> whiteboard.parse(call.arguments());
            case SequenceDiagramDrawing.NAME -> sequenceDiagrams.parse(call.arguments());
            case FlowchartDrawing.NAME -> flowcharts.parse(call.arguments());
            default -> null;
        };
    }

    /** Forgets a conversation (the chat's "New chat"); unknown ids are ignored. */
    public void forget(String conversationId)
    {
        if (conversationId != null)
        {
            conversations.remove(conversationId);
        }
    }

    private void evictStale()
    {
        Instant cutoff = Instant.now().minus(CONVERSATION_TTL);
        conversations.entrySet().removeIf(e -> e.getValue().lastUsed.isBefore(cutoff));
        if (conversations.size() >= MAX_CONVERSATIONS)
        {
            conversations.entrySet().stream()
                    .min((x, y) -> x.getValue().lastUsed.compareTo(y.getValue().lastUsed))
                    .ifPresent(oldest -> conversations.remove(oldest.getKey()));
        }
    }
}
