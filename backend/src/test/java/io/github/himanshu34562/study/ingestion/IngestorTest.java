package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.FakeEmbedder;
import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.documents.DocumentProcessing;

/** The pipeline's decisions: what is embedded, and how each kind of failure ends. */
class IngestorTest {

    private static final UUID DOC = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final DocumentProcessing.Claimed TAKEN =
            new DocumentProcessing.Claimed(DOC, OWNER, "notes.pdf", "application/pdf", 1, () -> null);

    private final DocumentProcessing documents = mock(DocumentProcessing.class);
    private final TextExtractor extractor = mock(TextExtractor.class);
    private final ChunkRepository chunks = mock(ChunkRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    // Mockito can't see into a final class with plain inheritance, but its inline mock maker can.
    private final EmbeddingProvider embedder = spy(new FakeEmbedder());
    private Ingestor ingestor;

    @BeforeEach
    void setUp() throws Exception {
        given(documents.claim(DOC, false)).willReturn(Optional.of(TAKEN));
        given(documents.markReady(TAKEN)).willReturn(true);
        given(documents.markFailed(eq(TAKEN), anyString())).willReturn(true);
        // Five pages of one chunk each, embedded two at a time.
        given(extractor.extract(any(), anyString())).willReturn(List.of(new PageText(1, "a"), new PageText(2, "b"),
                new PageText(3, "c"), new PageText(4, "d"), new PageText(5, "e")));
        ingestor = new Ingestor(documents, extractor, new TextChunker(100, 10), embedder, chunks, events,
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                new IngestionProperties(100, 10, 1000, Duration.ofSeconds(1), 2, 1, true, 3, Duration.ofSeconds(1),
                        Duration.ofSeconds(1), Duration.ofHours(1)));
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void embedsInBatchesThenMarksReady() {
        ingestor.process(DOC, false);

        then(embedder).should().embed(List.of("a", "b"));
        then(embedder).should().embed(List.of("c", "d"));
        then(embedder).should().embed(List.of("e"));
        then(documents).should().markReady(TAKEN);
        then(events).should().publishEvent((Object) new DocumentProcessed(DOC, OWNER, "notes.pdf", null));
    }

    @Test
    void chunksAlreadyEmbeddedAreNotPaidForAgain() {
        float[] known = embedder.embedOne("a");
        given(chunks.findVectors(eq("fake-hash-768"), any())).willReturn(Map.of(Sha256.hex("a"), known,
                Sha256.hex("b"), known, Sha256.hex("e"), known));

        ingestor.process(DOC, false);

        then(embedder).should().embed(List.of("c", "d"));
        then(embedder).should(never()).embed(List.of("a", "b"));
        then(embedder).should(never()).embed(List.of("e"));
        then(chunks).should().saveAll(DOC, "fake-hash-768", List.of(new Chunk(4, 5, "e", 0, 1)), List.of(known));
        then(chunks).should().deleteFrom(DOC, 5);
    }

    @Test
    void aiFailureKeepsFinishedBatchesAndHidesDetails() {
        doAnswer(call -> {
            List<String> texts = call.getArgument(0);
            if (texts.contains("c")) {
                throw new AiException("Gemini answered HTTP 429", true, null, null);
            }
            return call.callRealMethod();
        }).when(embedder).embed(anyList());

        ingestor.process(DOC, false);

        then(chunks).should(times(1)).saveAll(eq(DOC), anyString(), anyList(), anyList());
        then(documents).should().markFailed(TAKEN, "The AI service is not available right now. Try again later.");
        then(documents).should(never()).markReady(any());
    }

    @Test
    void noTextAndUnexpectedErrorsBecomeFailed() throws Exception {
        given(extractor.extract(any(), anyString())).willReturn(List.of(new PageText(1, "")));
        ingestor.process(DOC, false);
        then(documents).should().markFailed(TAKEN,
                "No text found in this file. Scanned pages (images) are not supported.");

        given(extractor.extract(any(), anyString())).willThrow(new IllegalStateException("internal detail"));
        ingestor.process(DOC, false);
        then(documents).should().markFailed(TAKEN, "Something went wrong while processing this file.");
    }

    @Test
    void shutdownAndDatabaseTroubleHandTheMessageBack() throws Exception {
        given(extractor.extract(any(), anyString())).willThrow(new DataAccessResourceFailureException("gone"));
        assertThatThrownBy(() -> ingestor.process(DOC, false)).isInstanceOf(DataAccessResourceFailureException.class);

        doThrow(new InterruptedException()).when(extractor).extract(any(), anyString());
        assertThatThrownBy(() -> ingestor.process(DOC, false)).isInstanceOf(IllegalStateException.class);

        then(documents).should(never()).markFailed(any(), any());
        then(documents).should(never()).markReady(any());
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
    }

    @Test
    void aWorkerThatWasReplacedTellsNobody() {
        given(documents.markReady(TAKEN)).willReturn(false);

        ingestor.process(DOC, false);

        verifyNoInteractions(events);
    }

    @Test
    void givingUpTellsTheUserOnlyIfTheDocumentWasUnfinished() {
        ingestor.giveUp(DOC);
        verifyNoInteractions(events);

        given(documents.giveUp(eq(DOC), anyString())).willReturn(Optional.of(TAKEN));
        ingestor.giveUp(DOC);
        then(events).should().publishEvent((Object) new DocumentProcessed(DOC, OWNER, "notes.pdf",
                "Processing did not finish after several tries."));
    }

    @Test
    void aDocumentSomeoneElseHasIsLeftAlone() {
        given(documents.claim(DOC, false)).willReturn(Optional.empty());

        ingestor.process(DOC, false);

        verifyNoInteractions(extractor, chunks, events);
    }
}
