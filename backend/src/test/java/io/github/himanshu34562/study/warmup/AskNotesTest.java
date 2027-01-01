package io.github.himanshu34562.study.warmup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.ingestion.Chunk;

/**
 * Tests AskNotes.findPassages, the whole warmup pipeline (chunk, embed, search, filter) in one
 * call. main() is not tested here: it calls System.exit, which would stop the test run; that is
 * why main() was kept thin.
 */
class AskNotesTest {

    // Text block: a multi-line string. A trailing \ joins the next line (no newline added).
    private static final String NOTES = """
            TCP is a connection-oriented protocol. It opens a connection with a three-way \
            handshake: SYN, SYN-ACK, ACK. Lost segments are retransmitted.

            Photosynthesis converts light energy into chemical energy inside chloroplasts. \
            Plants produce glucose and oxygen from carbon dioxide and water.

            Binary search halves a sorted range at every step, so it runs in logarithmic time. \
            It needs random access, so it suits arrays better than linked lists.
            """;

    @Test
    void findsTheRelevantPassageFirst() {
        List<InMemoryVectorStore.Hit> hits = AskNotes.findPassages(NOTES, "TCP handshake", 3);

        assertTrue(hits.get(0).chunk().text().contains("handshake"));
    }

    @Test
    void returnsAtMostK() {
        assertTrue(AskNotes.findPassages(NOTES, "energy time protocol", 2).size() <= 2);
    }

    @Test
    void passagesPointBackIntoTheNotes() {
        List<InMemoryVectorStore.Hit> hits = AskNotes.findPassages(NOTES, "glucose oxygen", 3);

        assertFalse(hits.isEmpty());
        // Offsets are citations: they must find exactly this text in the original notes.
        for (InMemoryVectorStore.Hit hit : hits) {
            Chunk c = hit.chunk();
            assertEquals(NOTES.substring(c.start(), c.end()), c.text());
        }
    }

    @Test
    void dropsPassagesWithNoSharedWords() {
        // Relies on "zzzz"/"qqqq" not colliding with a NOTES word in the fake's hash slots
        // (checked for this text; a rare collision is a known weakness of FakeEmbedder).
        assertTrue(AskNotes.findPassages(NOTES, "zzzz qqqq", 3).isEmpty());
    }

    @Test
    void emptyNotesGiveNoPassages() {
        assertTrue(AskNotes.findPassages("", "anything", 3).isEmpty());
    }
}
