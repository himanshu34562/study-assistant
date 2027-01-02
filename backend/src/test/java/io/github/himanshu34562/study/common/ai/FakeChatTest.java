package io.github.himanshu34562.study.common.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.common.ai.ChatProvider.ChatResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolSpec;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolUse;

class FakeChatTest {

    private static final ToolSpec TOOL = new ToolSpec("save", "", Map.of("type", "object", "properties", Map.of(
            "count", Map.of("type", "integer", "minimum", 2),
            "options", Map.of("type", "array", "minItems", 2, "items", Map.of("type", "string")))));

    private final ChatProvider chat = new FakeChat();

    @Test
    void aSlashCommandCallsTheToolWithItsArguments() {
        ChatResult result = ask("please\n/save {\"count\": 3}", ToolUse.AUTO);
        assertThat(result.toolCalls()).singleElement().satisfies(call -> {
            assertThat(call.name()).isEqualTo("save");
            assertThat(call.arguments()).isEqualTo(Map.of("count", 3));
        });
        assertThat(ask("/unknown {}", ToolUse.AUTO).toolCalls()).isEmpty();
        assertThat(ask("/save {}", ToolUse.NONE).toolCalls()).isEmpty();
    }

    @Test
    void aRequiredCallGetsArgumentsThatFitTheSchema() {
        assertThat(ask("anything", ToolUse.REQUIRED).toolCalls().getFirst().arguments())
                .isEqualTo(Map.of("count", 2, "options", List.of("options 1", "options 2")));
    }

    private ChatResult ask(String text, ToolUse use) {
        return chat.chat(List.of(new Message(Role.USER, text)), List.of(TOOL), use);
    }
}
