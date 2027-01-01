package io.github.himanshu34562.study.common.ai;

import java.util.List;

/**
 * A chat model: give it the whole conversation, get the next reply. It remembers nothing between
 * calls, so callers send the history every time. Phase 4 adds tools.
 */
public interface ChatProvider {

    /** Throws AiException when no usable reply came back. */
    ChatResult chat(List<Message> messages);

    /** SYSTEM = our instructions, USER = the person, ASSISTANT = the model's earlier replies. */
    enum Role { SYSTEM, USER, ASSISTANT }

    record Message(Role role, String text) {}

    /** model = which one answered; truncated = it hit the output limit in the middle of the text. */
    record ChatResult(String text, String model, boolean truncated) {}
}
