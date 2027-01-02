package io.github.himanshu34562.study.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.ChatProvider;
import io.github.himanshu34562.study.common.ai.ChatProvider.ChatResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.limit.UserLimit;
import io.github.himanshu34562.study.ingestion.ChunkSearch;
import io.github.himanshu34562.study.ingestion.Passage;

/** What a question leads to: which search, which prompt, and what is stored. */
class ChatServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID CHAT = UUID.randomUUID();
    private static final Passage TCP = new Passage(UUID.randomUUID(), "net.pdf", 3, 0, "tcp text", 0.9);

    private final ChunkSearch search = mock(ChunkSearch.class);
    private final ChatProvider model = mock(ChatProvider.class);
    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final AnswerCache cache = mock(AnswerCache.class);
    private final UserLimit limit = mock(UserLimit.class);
    private final ChatService service = new ChatService(search, model, new Conversations(conversations), cache, limit);

    @BeforeEach
    void setUp() {
        given(search.search(any(), anyString(), anyInt())).willReturn(List.of(TCP));
        given(model.chat(anyList())).willReturn(new ChatResult("It connects [1].", "m", false));
        given(conversations.saveExchange(any(), any(), any(), any(), any())).willReturn(CHAT);
    }

    @Test
    void aNewQuestionIsAnsweredFromThePassagesAndStored() {
        ChatService.Reply reply = service.ask(USER, null, "What  is\nTCP?");

        assertThat(reply.conversationId()).isEqualTo(CHAT);
        assertThat(reply.answer().citations()).singleElement().satisfies(c -> assertThat(c.page()).isEqualTo(3));
        then(conversations).should().saveExchange(null, USER, "What is TCP?", "What  is\nTCP?", reply.answer());
    }

    @Test
    void aCachedAnswerCostsNoAiCall() {
        Answer stored = new Answer("old [1]", List.of(new Citation(1, null, "net.pdf", 3, "x")), "m");
        given(cache.key(any(), any(), any())).willReturn("k");
        given(cache.get("k")).willReturn(Optional.of(stored));

        assertThat(service.ask(USER, null, "x").answer()).isEqualTo(stored);
        then(search).should(never()).search(any(), any(), anyInt());
        verifyNoInteractions(model);
    }

    @Test
    void onlyAnswersWithEvidenceAreCached() {
        given(cache.key(any(), any(), any())).willReturn("k");
        Answer answer = service.ask(USER, null, "x").answer();
        then(cache).should().put("k", answer);

        given(model.chat(anyList())).willReturn(new ChatResult(RagPrompt.NOT_FOUND, "m", false));
        service.ask(USER, null, "y");
        then(cache).should(times(1)).put(any(), any());
    }

    @Test
    void aFollowUpIsSearchedWithThePreviousQuestionAndSendsHistory() {
        given(conversations.exists(CHAT, USER)).willReturn(true);
        given(conversations.findMessages(eq(CHAT), anyInt())).willReturn(List.of(
                message("USER", "What is TCP?"), message("ASSISTANT", "A protocol [1].")));

        service.ask(USER, CHAT, "Why?");

        then(search).should().search(USER, "What is TCP?\nWhy?", ChatService.PASSAGES);
        ArgumentCaptor<List<Message>> sent = ArgumentCaptor.captor();
        then(model).should().chat(sent.capture());
        assertThat(sent.getValue()).hasSize(4);
        assertThat(sent.getValue().getLast().text()).endsWith("Question: Why?");
    }

    @Test
    void someoneElsesConversationIs404BeforeAnyAiCall() {
        assertThatThrownBy(() -> service.ask(USER, CHAT, "x")).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
        verifyNoInteractions(search, model);
    }

    @Test
    void withoutDocumentsTheModelIsNotAsked() {
        given(search.search(any(), anyString(), anyInt())).willReturn(List.of());

        assertThat(service.ask(USER, null, "x").answer().text()).startsWith("You have no documents");
        verifyNoInteractions(model);
    }

    @Test
    void aFailedAiCallStoresNothing() {
        given(model.chat(anyList())).willThrow(new AiException("busy", true, null, null));

        assertThatThrownBy(() -> service.ask(USER, null, "x")).isInstanceOf(AiException.class);
        then(conversations).should(never()).saveExchange(any(), any(), any(), any(), any());
    }

    @Test
    void aCutOffAnswerSaysSo() {
        given(model.chat(anyList())).willReturn(new ChatResult("Half [1]", "m", true));

        assertThat(service.ask(USER, null, "x").answer().text()).contains("cut off");
    }

    private static ChatMessage message(String role, String text) {
        return new ChatMessage(UUID.randomUUID(), role, text, List.of(), Instant.now());
    }
}
