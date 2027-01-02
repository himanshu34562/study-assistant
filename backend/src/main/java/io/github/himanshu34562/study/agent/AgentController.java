package io.github.himanshu34562.study.agent;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.github.himanshu34562.study.chat.Citation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /agent: like POST /chat, but the assistant can also do things. Same conversations. */
@RestController
class AgentController {

    private final AgentService agent;

    AgentController(AgentService agent) {
        this.agent = agent;
    }

    /** conversationId null = start a new conversation. */
    record AgentRequest(UUID conversationId, @NotBlank @Size(max = 2000) String request) {}

    /** steps come from our code, not from the model: they are what really happened. */
    record AgentResponse(UUID conversationId, String answer, List<Citation> citations, List<AgentRun.Step> steps) {}

    @PostMapping("/agent")
    AgentResponse handle(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AgentRequest request) {
        AgentService.Reply reply = agent.handle(UUID.fromString(jwt.getSubject()), request.conversationId(),
                request.request().strip());
        return new AgentResponse(reply.conversationId(), reply.answer().text(), reply.answer().citations(), reply.steps());
    }
}
