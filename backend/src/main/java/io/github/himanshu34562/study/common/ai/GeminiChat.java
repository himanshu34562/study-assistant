package io.github.himanshu34562.study.common.ai;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Chat with one Gemini model (generateContent). Google now steers people to its newer Interactions
 * API; this one still works, and keeps the whole conversation on our side.
 */
final class GeminiChat implements ChatProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiChat.class);

    private final GeminiClient gemini;
    private final String model;
    private final int maxOutputTokens;
    private final Retrier retrier;

    GeminiChat(GeminiClient gemini, String model, int maxOutputTokens, Retrier retrier) {
        this.gemini = gemini;
        this.model = model;
        this.maxOutputTokens = maxOutputTokens;
        this.retrier = retrier;
    }

    @Override
    public ChatResult chat(List<Message> messages, List<ToolSpec> tools, ToolUse use) {
        // Gemini takes the instructions apart from the conversation, and calls the assistant "model".
        List<Part> system = messages.stream().filter(m -> m.role() == Role.SYSTEM).map(m -> Part.text(m.text())).toList();
        List<Content> turns = messages.stream().filter(m -> m.role() != Role.SYSTEM)
                .map(GeminiChat::content).toList();
        // No temperature: current Gemini models ignore it.
        Request request = new Request(system.isEmpty() ? null : new Content(null, system), turns,
                new Config(maxOutputTokens), tools.isEmpty() ? null : List.of(new Tools(tools)),
                tools.isEmpty() ? null : new ToolConfig(new CallingConfig(switch (use) {
                    case AUTO -> "AUTO";
                    case REQUIRED -> "ANY";
                    case NONE -> "NONE";
                })));
        return retrier.call(1, () -> read(gemini.call(model, "generateContent", request, Response.class)));
    }

    // Tool results travel in a "user" turn: to Gemini, everything that isn't the model is the user.
    private static Content content(Message m) {
        return switch (m.role()) {
            case TOOL -> new Content("user", m.toolResults().stream().map(r -> new Part(null, null, null, null,
                    new FunctionResponse(r.call().id(), r.call().name(), Map.of("result", r.text())))).toList());
            case ASSISTANT -> new Content("model", m.toolCalls().isEmpty() ? List.of(Part.text(m.text()))
                    : m.toolCalls().stream().map(c -> new Part(null, null, c.signature(),
                            new FunctionCall(c.id(), c.name(), c.arguments()), null)).toList());
            default -> new Content("user", List.of(Part.text(m.text())));
        };
    }

    private ChatResult read(Response response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiException(model + " gave no answer (the question may have been blocked)", false, null, null);
        }
        Candidate candidate = response.candidates().getFirst();
        List<Part> parts = candidate.content() == null || candidate.content().parts() == null
                ? List.of() : candidate.content().parts();
        String text = parts.stream().filter(part -> part.text() != null && !Boolean.TRUE.equals(part.thought()))
                .map(Part::text).collect(Collectors.joining()).strip();
        List<ToolCall> calls = parts.stream().filter(part -> part.functionCall() != null).map(part -> {
            FunctionCall call = part.functionCall();
            return new ToolCall(call.id() == null ? UUID.randomUUID().toString() : call.id(), call.name(),
                    call.args() == null ? Map.of() : call.args(), part.thoughtSignature());
        }).toList();
        if (text.isEmpty() && calls.isEmpty()) {
            throw new AiException(model + " gave an empty answer (" + candidate.finishReason() + ")", false, null, null);
        }
        if (response.usageMetadata() != null) {
            log.info("{}: {} tokens in, {} out", model, response.usageMetadata().promptTokenCount(),
                    response.usageMetadata().candidatesTokenCount());
        }
        return new ChatResult(text, model, "MAX_TOKENS".equals(candidate.finishReason()), calls);
    }

    // The JSON shapes of generateContent. Null fields are left out of the request.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Request(Content systemInstruction, List<Content> contents, Config generationConfig,
            List<Tools> tools, ToolConfig toolConfig) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Content(String role, List<Part> parts) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Part(String text, Boolean thought,  // thought = the model's reasoning, not its answer
            String thoughtSignature, FunctionCall functionCall, FunctionResponse functionResponse) {
        static Part text(String text) {
            return new Part(text, null, null, null, null);
        }
    }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record FunctionCall(String id, String name, Map<String, Object> args) {}
    record FunctionResponse(String id, String name, Map<String, Object> response) {}
    record Tools(List<ToolSpec> functionDeclarations) {}  // ToolSpec has the field names Gemini expects
    record ToolConfig(CallingConfig functionCallingConfig) {}
    record CallingConfig(String mode) {}
    record Config(int maxOutputTokens) {}
    record Response(List<Candidate> candidates, Usage usageMetadata) {}
    record Candidate(Content content, String finishReason) {}
    record Usage(int promptTokenCount, int candidatesTokenCount) {}
}
