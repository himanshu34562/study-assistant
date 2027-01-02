package io.github.himanshu34562.study.chat;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;

/** Stored conversations, for this module and the agent: both write into the same ones. */
@Service
public class Conversations {

    private static final int HISTORY = 6;  // messages sent along, so "explain that again" works
    private static final int TITLE_LENGTH = 80;

    private final ConversationRepository conversations;

    Conversations(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    /** The latest messages, oldest first; none for a new conversation (null). 404 if it isn't the user's. */
    public List<Message> history(UUID userId, UUID conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        requireOwn(userId, conversationId);
        return conversations.findMessages(conversationId, HISTORY).stream()
                .map(m -> new Message(Role.valueOf(m.role()), m.content())).toList();
    }

    /** Stores a question with its answer; conversationId null starts a new one. Returns its id. */
    public UUID save(UUID userId, UUID conversationId, String question, Answer answer) {
        String title = Citations.shorten(question.strip().replaceAll("\\s+", " "), TITLE_LENGTH);
        return conversations.saveExchange(conversationId, userId, title, question, answer);
    }

    /** 404 for someone else's conversation too, so ids can't be probed. */
    void requireOwn(UUID userId, UUID conversationId) {
        if (!conversations.exists(conversationId, userId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such conversation.");
        }
    }
}
