package io.github.himanshu34562.study.chat;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.himanshu34562.study.common.ai.ChatProvider;
import io.github.himanshu34562.study.common.ai.ChatProvider.ChatResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;
import io.github.himanshu34562.study.common.limit.UserLimit;
import io.github.himanshu34562.study.ingestion.ChunkSearch;
import io.github.himanshu34562.study.ingestion.Passage;

/**
 * RAG: find the passages that fit the question, let the model answer from them, store the
 * exchange. Deliberately not @Transactional: the AI calls take seconds, and a transaction would
 * hold a database connection all that time. If the AI fails, nothing is stored.
 */
@Service
class ChatService {

    static final int PASSAGES = 6;
    private static final int HISTORY = 6;  // messages sent along, so "explain that again" works
    private static final int TITLE_LENGTH = 80;

    private final ChunkSearch search;
    private final ChatProvider chat;
    private final ConversationRepository conversations;
    private final AnswerCache cache;
    private final UserLimit limit;

    record Reply(UUID conversationId, Answer answer) {}

    ChatService(ChunkSearch search, ChatProvider chat, ConversationRepository conversations,
            AnswerCache cache, UserLimit limit) {
        this.search = search;
        this.chat = chat;
        this.conversations = conversations;
        this.cache = cache;
        this.limit = limit;
    }

    Reply ask(UUID userId, UUID conversationId, String question) {
        List<Message> history = conversationId == null ? List.of() : history(userId, conversationId);
        limit.check(userId);
        Answer answer = history.isEmpty() ? cachedAnswer(userId, question) : answer(userId, history, question);
        return new Reply(conversations.saveExchange(conversationId, userId, title(question), question, answer), answer);
    }

    // Only for the first question of a conversation: later answers also depend on what came before.
    private Answer cachedAnswer(UUID userId, String question) {
        String key = cache.key(userId, search.libraryVersion(userId), question);
        return cache.get(key).orElseGet(() -> {
            Answer answer = answer(userId, List.of(), question);
            if (!answer.citations().isEmpty()) {  // "not found" gets a fresh chance next time
                cache.put(key, answer);
            }
            return answer;
        });
    }

    private Answer answer(UUID userId, List<Message> history, String question) {
        List<Passage> passages = search.search(userId, searchText(history, question), PASSAGES);
        if (passages.isEmpty()) {  // no AI call: there is nothing to answer from
            return new Answer("You have no documents that are ready yet. Upload a PDF or slides first.", List.of(), null);
        }
        ChatResult result = chat.chat(RagPrompt.build(history, passages, question));
        Answer answer = RagPrompt.read(result.text(), passages, result.model());
        return result.truncated()
                ? new Answer(answer.text() + "\n\n(This answer was cut off because it got too long.)",
                        answer.citations(), answer.model())
                : answer;
    }

    // "Why?" alone finds nothing useful, so a follow-up is searched together with the question
    // before it. Simple, and no extra AI call; it can blur the search when the topic changes.
    private static String searchText(List<Message> history, String question) {
        return history.stream().filter(m -> m.role() == Role.USER).reduce((first, second) -> second)
                .map(previous -> previous.text() + "\n" + question).orElse(question);
    }

    private List<Message> history(UUID userId, UUID conversationId) {
        requireOwn(userId, conversationId);
        return conversations.findMessages(conversationId, HISTORY).stream()
                .map(m -> new Message(Role.valueOf(m.role()), m.content())).toList();
    }

    /** 404 for someone else's conversation too, so ids can't be probed. */
    void requireOwn(UUID userId, UUID conversationId) {
        if (!conversations.exists(conversationId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such conversation.");
        }
    }

    private static String title(String question) {
        return RagPrompt.shorten(question.strip().replaceAll("\\s+", " "), TITLE_LENGTH);
    }
}
