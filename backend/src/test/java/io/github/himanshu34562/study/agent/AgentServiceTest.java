package io.github.himanshu34562.study.agent;

import static io.github.himanshu34562.study.agent.ScriptedChat.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.chat.Conversations;
import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolCall;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolUse;
import io.github.himanshu34562.study.common.limit.UserLimit;
import io.github.himanshu34562.study.documents.DocumentProcessing;
import io.github.himanshu34562.study.ingestion.ChunkSearch;
import io.github.himanshu34562.study.ingestion.Passage;
import jakarta.validation.Validation;
import tools.jackson.databind.json.JsonMapper;

/** The loop: tools run, results go back, and it always stops. The model follows a script. */
class AgentServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID DOCUMENT = UUID.randomUUID();
    private static final Passage TCP = new Passage(DOCUMENT, "net.pdf", 3, 0, "tcp text", 0.9);
    private static final ToolCall SEARCH = call("search_documents", Map.of("query", "tcp"));
    private static final ToolCall ADD = call("add_to_revision_list", Map.of("topic", "TCP"));

    private final ScriptedChat model = new ScriptedChat();
    private final ChunkSearch search = mock(ChunkSearch.class);
    private final RevisionRepository items = mock(RevisionRepository.class);
    private final DocumentProcessing documents = mock(DocumentProcessing.class);
    private final Conversations conversations = mock(Conversations.class);
    private final AgentService agent = agent(Duration.ofMinutes(1));

    private AgentService agent(Duration maxTime) {
        ToolBox tools = new ToolBox(List.of(new DocumentTools.Search(search), new RevisionTools.Add(items),
                new RevisionTools.ListItems(items), new RevisionTools.MarkDone(items)), new JsonMapper(),
                Validation.buildDefaultValidatorFactory().getValidator());
        return new AgentService(model, tools, documents, conversations, mock(UserLimit.class),
                new AgentProperties(4, 5, maxTime));
    }

    @BeforeEach
    void setUp() {
        given(documents.readyDocuments(USER)).willReturn(Map.of(DOCUMENT, "net.pdf"));
        given(search.search(any(), anyString(), anyInt(), any())).willReturn(List.of(TCP));
        given(items.add(any(), anyString(), anyString()))
                .willAnswer(c -> Optional.of(item(c.getArgument(1))));
    }

    private static RevisionItem item(String topic) {
        return new RevisionItem(UUID.randomUUID(), topic, "", false, Instant.now());
    }

    private AgentService.Reply ask(String request) {
        return agent.handle(USER, null, request);
    }

    @Test
    void aToolResultGoesBackAndTheAnswerCitesIt() {
        model.calls(SEARCH).says("It is reliable [1]. [7]");

        AgentService.Reply reply = ask("is tcp reliable?");

        List<Message> second = model.sent.get(1);
        assertThat(second).extracting(Message::role).containsExactly(Role.SYSTEM, Role.USER, Role.ASSISTANT, Role.TOOL);
        assertThat(second.get(2).toolCalls()).containsExactly(SEARCH);
        assertThat(model.lastResults()).singleElement().asString().contains("[1] net.pdf, page 3\ntcp text");
        assertThat(reply.answer().text()).isEqualTo("It is reliable [1].");  // [7] was invented
        assertThat(reply.answer().citations()).singleElement().satisfies(c -> assertThat(c.page()).isEqualTo(3));
        assertThat(reply.steps()).extracting(AgentRun.Step::text).containsExactly("Searched your documents for \"tcp\"");
        then(conversations).should().save(USER, null, "is tcp reliable?", reply.answer());
    }

    @Test
    void theModelKnowsTheDocumentsByNumber() {
        model.calls(call("search_documents", Map.of("query", "x", "document", 1)))
                .calls(call("search_documents", Map.of("query", "x", "document", 2))).says("ok");

        ask("x");

        assertThat(model.sent.getFirst().getFirst().text()).endsWith("1. net.pdf\n");
        then(search).should().search(USER, "x", 5, DOCUMENT);
        assertThat(model.lastResults()).singleElement().asString().startsWith("Error: There is no document 2");
    }

    @Test
    void samePassageKeepsItsNumber() {
        model.calls(SEARCH).calls(SEARCH).says("a [1] b [2]");
        assertThat(ask("x").answer().text()).isEqualTo("a [1] b");
    }

    @Test
    void mistakesOfTheModelBecomeErrorsItCanRead() {
        model.calls(call("drop_database", Map.of()), call("search_documents", Map.of()),
                call("search_documents", Map.of("query", Map.of("a", 1))), call("mark_revision_item_done", Map.of("item", 1)))
                .says("sorry");

        assertThat(ask("x").answer().text()).isEqualTo("sorry");

        assertThat(model.lastResults()).satisfiesExactly(
                r -> assertThat(r).contains("no tool called drop_database"),
                r -> assertThat(r).isEqualTo("Error: query must not be blank."),
                r -> assertThat(r).contains("do not fit the schema"),
                r -> assertThat(r).contains("Call list_revision_items first"));
    }

    @Test
    void aBrokenToolDoesNotStopTheRun() {
        given(search.search(any(), anyString(), anyInt(), any())).willThrow(new IllegalStateException("secret detail"));
        model.calls(SEARCH).says("It did not work.");

        assertThat(ask("x").answer().text()).isEqualTo("It did not work.");
        assertThat(model.lastResults()).singleElement().asString().startsWith("Error").doesNotContain("secret");
    }

    @Test
    void aModelThatNeverStopsIsStopped() {
        model.calls(SEARCH).forever();

        assertThat(ask("x").answer().text()).isEqualTo("out of steps");
        assertThat(model.uses).containsExactly(ToolUse.AUTO, ToolUse.AUTO, ToolUse.AUTO, ToolUse.NONE);
    }

    @Test
    void tooManyCallsAtOnceAreRefusedButAllGetAResult() {
        model.calls(IntStream.range(0, 8).mapToObj(i -> ADD).toArray(ToolCall[]::new)).says("done");

        AgentService.Reply reply = ask("x");

        assertThat(reply.steps()).hasSize(5);
        assertThat(model.lastResults()).hasSize(8).last().asString().contains("too many tool calls");
        assertThat(model.uses.getLast()).isEqualTo(ToolUse.NONE);
    }

    @Test
    void afterTheTimeLimitTheModelHasToAnswer() {
        model.says("quick");
        agent(Duration.ZERO).handle(USER, null, "x");
        assertThat(model.uses).containsExactly(ToolUse.NONE);
    }

    @Test
    void ifTheModelFailsAfterWorkWasDoneTheUserHearsWhatWasDone() {
        model.calls(ADD).fails();

        AgentService.Reply reply = ask("add tcp");

        assertThat(reply.answer().text()).contains("stopped before it could finish", "- Added to your revision list: TCP");
        then(conversations).should().save(any(), any(), any(), any());
    }

    @Test
    void ifNothingWasDoneAFailureIsAFailure() {
        model.calls(SEARCH).fails();

        assertThatThrownBy(() -> ask("x")).isInstanceOf(AiException.class);
        then(conversations).should(never()).save(any(), any(), any(), any());
    }

    @Test
    void anItemIsMarkedByTheNumberThatWasShown() {
        RevisionItem tcp = item("TCP");
        given(items.find(USER, 50)).willReturn(List.of(item("UDP"), tcp));
        given(items.setDone(USER, tcp.id(), true)).willReturn(Optional.of(tcp));
        model.calls(call("list_revision_items", Map.of())).calls(call("mark_revision_item_done", Map.of("item", 2))).says("ok");

        assertThat(ask("done with tcp").steps()).extracting(AgentRun.Step::text)
                .containsExactly("Looked at your revision list", "Marked as done: TCP");
        then(items).should().setDone(USER, tcp.id(), true);
    }
}
