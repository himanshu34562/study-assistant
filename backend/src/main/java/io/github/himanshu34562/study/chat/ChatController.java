package io.github.himanshu34562.study.chat;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.github.himanshu34562.study.chat.ConversationRepository.Conversation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /chat asks a question; GET /conversations and /conversations/{id} show earlier ones. */
@RestController
class ChatController {

    private static final int LIST_LIMIT = 50;
    private static final int MESSAGE_LIMIT = 200;

    private final ChatService service;
    private final Conversations access;
    private final ConversationRepository conversations;

    ChatController(ChatService service, Conversations access, ConversationRepository conversations) {
        this.service = service;
        this.access = access;
        this.conversations = conversations;
    }

    /** conversationId null = start a new conversation. */
    record ChatRequest(UUID conversationId, @NotBlank @Size(max = 2000) String question) {}

    record ChatResponse(UUID conversationId, String answer, List<Citation> citations) {}

    @PostMapping("/chat")
    ChatResponse ask(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChatRequest request) {
        ChatService.Reply reply = service.ask(userId(jwt), request.conversationId(), request.question().strip());
        return new ChatResponse(reply.conversationId(), reply.answer().text(), reply.answer().citations());
    }

    @GetMapping("/conversations")
    List<Conversation> list(@AuthenticationPrincipal Jwt jwt) {
        return conversations.findNewest(userId(jwt), LIST_LIMIT);
    }

    /** The newest 200 messages, oldest first. */
    @GetMapping("/conversations/{id}")
    List<ChatMessage> messages(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        access.requireOwn(userId(jwt), id);
        return conversations.findMessages(id, MESSAGE_LIMIT);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
