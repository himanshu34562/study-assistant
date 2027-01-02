package io.github.himanshu34562.study.agent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.github.himanshu34562.study.chat.Answer;
import io.github.himanshu34562.study.chat.Citations;
import io.github.himanshu34562.study.chat.Conversations;
import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.ChatProvider;
import io.github.himanshu34562.study.common.ai.ChatProvider.ChatResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolCall;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolUse;
import io.github.himanshu34562.study.common.limit.UserLimit;
import io.github.himanshu34562.study.documents.DocumentProcessing;

/**
 * The agent: ask the model, run the tools it wants, send back the results, and repeat until it
 * answers with text. The model decides what to do; this loop decides how long it may go on.
 */
@Service
class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);
    private static final int COST = 2;  // of the user limit: a request needs at least twice the AI calls of a question
    private static final int DOCUMENTS = 50;

    private final ChatProvider chat;
    private final ToolBox tools;
    private final DocumentProcessing documents;
    private final Conversations conversations;
    private final UserLimit limit;
    private final AgentProperties settings;

    AgentService(ChatProvider chat, ToolBox tools, DocumentProcessing documents, Conversations conversations,
            UserLimit limit, AgentProperties settings) {
        this.chat = chat;
        this.tools = tools;
        this.documents = documents;
        this.conversations = conversations;
        this.limit = limit;
        this.settings = settings;
    }

    record Reply(UUID conversationId, Answer answer, List<AgentRun.Step> steps) {}

    /** Not @Transactional, like ChatService: each tool saves its own work. */
    Reply handle(UUID userId, UUID conversationId, String request) {
        List<Message> history = conversations.history(userId, conversationId);
        limit.check(userId, COST);
        AgentRun run = new AgentRun(userId, newestDocuments(userId));
        Answer answer;
        try {
            answer = loop(run, AgentPrompt.build(run.documents(), history, request));
        } catch (AiException e) {
            if (!run.hasResults()) {
                throw e;  // nothing happened, so a plain 503 is the whole truth
            }
            log.warn("The model failed after tools had already run: {}", e.getMessage());
            answer = finish(run, "The AI service stopped before it could finish. This much is done:\n"
                    + run.steps().stream().map(step -> "- " + step.text()).collect(Collectors.joining("\n")), null);
        }
        return new Reply(conversations.save(userId, conversationId, request, answer), answer, run.steps());
    }

    private Answer loop(AgentRun run, List<Message> messages) {
        long start = System.nanoTime();
        int toolCalls = 0;
        for (int step = 1; ; step++) {
            boolean last = step == settings.maxSteps() || toolCalls >= settings.maxToolCalls()
                    || System.nanoTime() - start > settings.maxTime().toNanos();
            // NONE forbids more calls, so the last step always ends in an answer.
            ChatResult result = chat.chat(messages, tools.specs(), last ? ToolUse.NONE : ToolUse.AUTO);
            if (last || result.toolCalls().isEmpty()) {
                log.info("Agent: {} model calls, {} tool calls, {} ms", step, toolCalls, (System.nanoTime() - start) / 1_000_000);
                return finish(run, result.text() + (result.truncated() ? "\n\n(This answer was cut off because it got too long.)" : ""),
                        result.model());
            }
            List<ToolResult> results = new ArrayList<>();
            for (ToolCall call : result.toolCalls()) {
                // Every call needs a result, even one we refuse to run.
                results.add(new ToolResult(call, ++toolCalls > settings.maxToolCalls()
                        ? "Error: too many tool calls. Answer with what you have." : tools.run(run, call)));
                log.info("Agent tool {}", call.name());  // not the arguments: they are the user's text
            }
            messages.add(Message.toolCalls(result.toolCalls()));
            messages.add(Message.toolResults(results));
        }
    }

    private static Answer finish(AgentRun run, String text, String model) {
        String all = text + run.attachments().stream().map(a -> "\n\n" + a).collect(Collectors.joining());
        return Citations.read(all, run.sources(), model);
    }

    // uuidv7 ids are time-ordered, so the biggest is the newest.
    private List<AgentRun.Doc> newestDocuments(UUID userId) {
        return documents.readyDocuments(userId).entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<UUID, String> e) -> e.getKey().toString()).reversed())
                .limit(DOCUMENTS).map(e -> new AgentRun.Doc(e.getKey(), e.getValue())).toList();
    }
}
