package io.github.himanshu34562.study.agent;

import static io.github.himanshu34562.study.agent.ScriptedChat.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.himanshu34562.study.common.ai.ChatProvider.ToolUse;
import io.github.himanshu34562.study.ingestion.ChunkSearch;
import io.github.himanshu34562.study.ingestion.DocumentText;
import io.github.himanshu34562.study.ingestion.Passage;
import tools.jackson.databind.json.JsonMapper;

/** Only questions that make sense are stored, whatever the model sends. */
class QuizMakerTest {

    private static final UUID USER = UUID.randomUUID();
    private static final AgentRun.Doc DOC = new AgentRun.Doc(UUID.randomUUID(), "net.pdf");

    private final ScriptedChat model = new ScriptedChat();
    private final ChunkSearch search = mock(ChunkSearch.class);
    private final DocumentText texts = mock(DocumentText.class);
    private final QuizRepository quizzes = mock(QuizRepository.class);
    private final QuizMaker maker = new QuizMaker(search, texts, model, quizzes, new JsonMapper(), new Random(1));

    private static Map<String, Object> question(Map<String, Object> changes) {
        Map<String, Object> q = new HashMap<>(Map.of("question", "Which is reliable?", "options", List.of("UDP", "TCP", "IP", "ARP"),
                "correct", 2, "explanation", "It resends.", "source", 1));
        q.putAll(changes);
        return q;
    }

    private void modelSends(Object... questions) {
        given(texts.sample(any(), any(), anyInt()))
                .willReturn(List.of(new Passage(DOC.id(), "net.pdf", 4, 0, "tcp resends", 1)));
        model.calls(call("save_quiz", Map.of("questions", List.of(questions))));
    }

    private List<Quiz.Question> stored() {
        ArgumentCaptor<List<Quiz.Question>> saved = ArgumentCaptor.captor();
        then(quizzes).should().save(any(), any(), saved.capture());
        return saved.getValue();
    }

    @Test
    void theRightOptionIsStillRightAfterShuffling() {
        modelSends(question(Map.of()), question(Map.of("question", "2")), question(Map.of("question", "3")));

        assertThat(maker.make(USER, DOC, null, 5).questions()).isEqualTo(3);

        assertThat(model.uses).containsExactly(ToolUse.REQUIRED);
        assertThat(stored()).allSatisfy(q -> {
            assertThat(q.options().get(q.correct())).isEqualTo("TCP");
            assertThat(q.page()).isEqualTo(4);
        }).extracting(Quiz.Question::number).containsExactly(1, 2, 3);
        assertThat(stored()).extracting(Quiz.Question::correct).isNotEqualTo(List.of(1, 1, 1));
    }

    @Test
    void unusableQuestionsAreDropped() {
        modelSends(question(Map.of("options", List.of("a", "b", "c"))), question(Map.of("options", List.of("a", "A ", "b", "c"))),
                question(Map.of("correct", 0)), question(Map.of("correct", 5)), question(Map.of("source", 2)),
                question(Map.of("question", " ")), question(Map.of("question", "good")));

        maker.make(USER, DOC, null, 5);

        assertThat(stored()).singleElement().satisfies(q -> assertThat(q.question()).isEqualTo("good"));
    }

    @Test
    void neverMoreThanAskedFor() {
        modelSends(question(Map.of()), question(Map.of()), question(Map.of()));
        assertThat(maker.make(USER, DOC, null, 2).questions()).isEqualTo(2);
    }

    @Test
    void nothingUsableStoresNothing() {
        modelSends();
        assertThatThrownBy(() -> maker.make(USER, DOC, null, 5)).isInstanceOf(ToolException.class);
        verifyNoInteractions(quizzes);
    }

    @Test
    void aReplyInTheWrongShapeStoresNothing() {
        modelSends();
        model.calls(call("save_quiz", Map.of("questions", "none")));
        assertThatThrownBy(() -> maker.make(USER, DOC, null, 5)).isInstanceOf(ToolException.class);
        assertThatThrownBy(() -> maker.make(USER, DOC, null, 5)).isInstanceOf(ToolException.class);
        verifyNoInteractions(quizzes);
    }

    @Test
    void aTopicIsSearchedForInsideTheDocument() {
        given(search.search(USER, "tcp", 12, DOC.id())).willReturn(List.of());
        assertThatThrownBy(() -> maker.make(USER, DOC, "tcp", 5)).isInstanceOf(ToolException.class)
                .hasMessageContaining("no text");
    }

    @Test
    void noQuizAboutATopicTheSourcesDoNotCover() {
        modelSends();
        model.calls(call("save_quiz", Map.of("topicCovered", false, "questions", List.of(question(Map.of())))));
        assertThatThrownBy(() -> maker.make(USER, DOC, null, 5)).isInstanceOf(ToolException.class);
        assertThatThrownBy(() -> maker.make(USER, DOC, null, 5)).isInstanceOf(ToolException.class)
                .hasMessageContaining("do not seem to cover this");
        verifyNoInteractions(quizzes);
    }
}
