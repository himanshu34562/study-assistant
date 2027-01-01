package io.github.himanshu34562.study.common.ai;

import java.util.List;

/** Offline stand-in: repeats the last line it was asked, and always claims source 1. */
public final class FakeChat implements ChatProvider {

    @Override
    public ChatResult chat(List<Message> messages) {
        String[] lines = messages.getLast().text().strip().split("\n");
        return new ChatResult("Fake answer to \"" + lines[lines.length - 1] + "\" [1]", "fake-chat", false);
    }
}
