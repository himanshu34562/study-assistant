package io.github.himanshu34562.study.common.ai;

import java.util.List;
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
    public ChatResult chat(List<Message> messages) {
        // Gemini takes the instructions apart from the conversation, and calls the assistant "model".
        List<Part> system = messages.stream().filter(m -> m.role() == Role.SYSTEM).map(m -> new Part(m.text())).toList();
        List<Content> turns = messages.stream().filter(m -> m.role() != Role.SYSTEM)
                .map(m -> new Content(m.role() == Role.USER ? "user" : "model", List.of(new Part(m.text()))))
                .toList();
        // No temperature: current Gemini models ignore it.
        Request request = new Request(system.isEmpty() ? null : new Content(null, system), turns,
                new Config(maxOutputTokens));
        return retrier.call(1, () -> read(gemini.call(model, "generateContent", request, Response.class)));
    }

    private ChatResult read(Response response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
            throw new AiException(model + " gave no answer (the question may have been blocked)", false, null, null);
        }
        Candidate candidate = response.candidates().getFirst();
        String text = candidate.content() == null || candidate.content().parts() == null ? ""
                : candidate.content().parts().stream()
                        .filter(part -> part.text() != null && !Boolean.TRUE.equals(part.thought()))
                        .map(Part::text).collect(Collectors.joining()).strip();
        if (text.isEmpty()) {
            throw new AiException(model + " gave an empty answer (" + candidate.finishReason() + ")", false, null, null);
        }
        if (response.usageMetadata() != null) {
            log.info("{}: {} tokens in, {} out", model, response.usageMetadata().promptTokenCount(),
                    response.usageMetadata().candidatesTokenCount());
        }
        return new ChatResult(text, model, "MAX_TOKENS".equals(candidate.finishReason()));
    }

    // The JSON shapes of generateContent. Null fields are left out of the request.
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Request(Content systemInstruction, List<Content> contents, Config generationConfig) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Content(String role, List<Part> parts) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Part(String text, Boolean thought) {  // thought = the model's reasoning, not its answer
        Part(String text) {
            this(text, null);
        }
    }
    record Config(int maxOutputTokens) {}
    record Response(List<Candidate> candidates, Usage usageMetadata) {}
    record Candidate(Content content, String finishReason) {}
    record Usage(int promptTokenCount, int candidatesTokenCount) {}
}
