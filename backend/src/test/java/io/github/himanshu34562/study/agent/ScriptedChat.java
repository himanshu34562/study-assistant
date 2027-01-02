package io.github.himanshu34562.study.agent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.ChatProvider;

/** A chat model that gives prepared replies in order and remembers what it was sent. null = it fails. */
final class ScriptedChat implements ChatProvider {

    final List<List<Message>> sent = new ArrayList<>();
    final List<ToolUse> uses = new ArrayList<>();
    private final Deque<ChatResult> replies = new ArrayDeque<>();
    private boolean repeatLast;

    ScriptedChat says(String text) {
        replies.add(new ChatResult(text, "m", false));
        return this;
    }

    ScriptedChat calls(ToolCall... calls) {
        replies.add(new ChatResult("", "m", false, List.of(calls)));
        return this;
    }

    ScriptedChat fails() {
        replies.add(new ChatResult(null, null, false));
        return this;
    }

    /** The last reply comes again and again. */
    ScriptedChat forever() {
        repeatLast = true;
        return this;
    }

    static ToolCall call(String tool, Map<String, Object> arguments) {
        return new ToolCall("id", tool, arguments, "sig");
    }

    @Override
    public ChatResult chat(List<Message> messages, List<ToolSpec> tools, ToolUse use) {
        sent.add(List.copyOf(messages));
        uses.add(use);
        ChatResult reply = repeatLast && replies.size() == 1 ? replies.getFirst() : replies.remove();
        if (reply.text() == null) {
            throw new AiException("busy", true, null, null);
        }
        return use == ToolUse.NONE && !reply.toolCalls().isEmpty() ? new ChatResult("out of steps", "m", false) : reply;
    }

    /** What the model was told about its latest tool calls. */
    List<String> lastResults() {
        return sent.getLast().getLast().toolResults().stream().map(ToolResult::text).toList();
    }
}
