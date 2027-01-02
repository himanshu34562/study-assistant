package io.github.himanshu34562.study.common.ai;

import java.util.List;
import java.util.Map;

/**
 * A chat model: give it the whole conversation, get the next reply. It remembers nothing between
 * calls, so callers send the history every time.
 *
 * <p>With tools, the reply may be a request to run some of them instead of text. The model never
 * runs anything itself: our code does, and sends the results back in the next call.
 */
public interface ChatProvider {

    /** Throws AiException when no usable reply came back. */
    ChatResult chat(List<Message> messages, List<ToolSpec> tools, ToolUse use);

    default ChatResult chat(List<Message> messages) {
        return chat(messages, List.of(), ToolUse.NONE);
    }

    /** SYSTEM = our instructions, USER = the person, ASSISTANT = the model, TOOL = results of its tool calls. */
    enum Role { SYSTEM, USER, ASSISTANT, TOOL }

    /** AUTO = text or tool calls, as the model sees fit; REQUIRED = a tool call; NONE = text only. */
    enum ToolUse { AUTO, REQUIRED, NONE }

    /** toolCalls only on ASSISTANT messages, toolResults only on TOOL messages. */
    record Message(Role role, String text, List<ToolCall> toolCalls, List<ToolResult> toolResults) {

        public Message(Role role, String text) {
            this(role, text, List.of(), List.of());
        }

        public static Message toolCalls(List<ToolCall> calls) {
            return new Message(Role.ASSISTANT, "", calls, List.of());
        }

        /** One result for each call of the message before, in the same order. */
        public static Message toolResults(List<ToolResult> results) {
            return new Message(Role.TOOL, "", List.of(), results);
        }
    }

    /** parameters is a JSON Schema of type object. The model reads the descriptions, so they are prompt text. */
    record ToolSpec(String name, String description, Map<String, Object> parameters) {}

    /** What the model wants to run. signature: opaque, must go back unchanged with the call (Gemini); may be null. */
    record ToolCall(String id, String name, Map<String, Object> arguments, String signature) {}

    record ToolResult(ToolCall call, String text) {}

    /** model = which one answered; truncated = it hit the output limit in the middle of the text. */
    record ChatResult(String text, String model, boolean truncated, List<ToolCall> toolCalls) {

        public ChatResult(String text, String model, boolean truncated) {
            this(text, model, truncated, List.of());
        }
    }
}
