package io.github.himanshu34562.study.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;
import io.github.himanshu34562.study.ingestion.Passage;

class RagPromptTest {

    private static final List<Passage> PASSAGES = List.of(passage("net.pdf", 3, "tcp text"),
            passage("net.pdf", 4, "udp text"), passage("os.pdf", 9, "x".repeat(400)));

    @Test
    void sourcesAreNumberedAndOldMarkersRemoved() {
        List<Message> prompt = RagPrompt.build(List.of(new Message(Role.USER, "What is TCP?"),
                new Message(Role.ASSISTANT, "A protocol [2], reliable [1][3].")), PASSAGES, "And UDP?");

        assertThat(prompt).extracting(Message::role).containsExactly(Role.SYSTEM, Role.USER, Role.ASSISTANT, Role.USER);
        assertThat(prompt.get(0).text()).contains("only the numbered sources", RagPrompt.NOT_FOUND);
        assertThat(prompt.get(2).text()).isEqualTo("A protocol, reliable.");
        assertThat(prompt.get(3).text()).contains("[1] net.pdf, page 3\ntcp text", "[2] net.pdf, page 4\nudp text")
                .endsWith("Question: And UDP?");
    }

    @Test
    void onlyUsedAndRealSourcesBecomeCitations() {
        Answer answer = Citations.read("TCP connects [3, 1]. UDP doesn't [7]. Done [1].", PASSAGES, "m");

        assertThat(answer.text()).isEqualTo("TCP connects [3][1]. UDP doesn't. Done [1].");
        assertThat(answer.citations()).extracting(Citation::number).containsExactly(1, 3);
        assertThat(answer.citations().get(0).page()).isEqualTo(3);
        assertThat(answer.citations().get(1).snippet()).hasSize(301).endsWith("…");
    }

    @Test
    void textWithoutMarkersStaysAsItIs() {
        Answer answer = Citations.read(RagPrompt.NOT_FOUND + " Cost: $5 \\ a[i] [note]", PASSAGES, "m");

        assertThat(answer.text()).isEqualTo(RagPrompt.NOT_FOUND + " Cost: $5 \\ a[i] [note]");
        assertThat(answer.citations()).isEmpty();
    }

    private static Passage passage(String filename, int page, String text) {
        return new Passage(UUID.randomUUID(), filename, page, 0, text, 0.9);
    }
}
