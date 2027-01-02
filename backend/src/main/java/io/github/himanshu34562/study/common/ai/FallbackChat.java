package io.github.himanshu34562.study.common.ai;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Asks the first model, and the second one if that fails. Useful because Gemini's limits are per model. */
final class FallbackChat implements ChatProvider {

    private static final Logger log = LoggerFactory.getLogger(FallbackChat.class);

    private final ChatProvider first;
    private final ChatProvider second;

    FallbackChat(ChatProvider first, ChatProvider second) {
        this.first = first;
        this.second = second;
    }

    @Override
    public ChatResult chat(List<Message> messages, List<ToolSpec> tools, ToolUse use) {
        try {
            return first.chat(messages, tools, use);
        } catch (AiException e) {
            if (Thread.currentThread().isInterrupted()) {
                throw e;  // shutting down, not a model problem
            }
            log.warn("Using the fallback chat model: {}", e.getMessage());
            return second.chat(messages, tools, use);
        }
    }
}
