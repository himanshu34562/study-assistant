package io.github.himanshu34562.study.warmup;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.himanshu34562.study.common.ai.FakeEmbedder;
import io.github.himanshu34562.study.ingestion.Chunk;
import io.github.himanshu34562.study.ingestion.TextChunker;



/**
 * Command-line RAG retrieval (warmup 3): reads a notes file, chunks and embeds it, and prints
 * the passages that best match a question, with their scores and character offsets.
 * It retrieves passages only; an AI writes the actual answer from them in Phase 3.
 *
 * Usage: java -cp target/classes io.github.himanshu34562.study.warmup.AskNotes notes.txt "question"
 * Exit codes (Unix convention): 0 ok, 1 cannot read the file, 2 wrong arguments.
 *
 * Design: main() only does I/O (arguments, file, printing, exit codes); the work is in
 * findPassages(), which tests can call without files or System.exit.
 */
public final class AskNotes {

    static final int CHUNK_SIZE = 300;    // characters per chunk
    static final int CHUNK_OVERLAP = 60;  // characters repeated from the previous chunk
    static final int TOP_K = 3;           // passages to print (at most)

    // Utility-class idiom: only static methods, so a private constructor stops 'new AskNotes()'.
    private AskNotes() {
    }

    // Entry point. Unlike C++'s argv, args[0] is the first real argument, not the program name.
    public static void main(String[] args) {
        if(args.length != 2) {
            System.err.println("usage: AskNotes <notes-file> <question>");
            // Stop here: without exit, the next line reads args[0] and crashes with
            // ArrayIndexOutOfBoundsException when no arguments are given.
            System.exit(2);
        }
        Path file = Path.of(args[0]);
        String question = args[1];

        String notes;
        try{
            // readString reads the whole file as UTF-8. It throws IOException (a checked
            // exception the compiler forces us to handle): missing file, no permission,
            // or bytes that are not valid UTF-8 (MalformedInputException).
            notes = Files.readString(file);
        } catch (IOException e) {
            System.err.println("cannot read " + file + ": " + e);
            System.exit(1);
            // The compiler doesn't know exit() never returns; without this return,
            // 'notes' would count as possibly unassigned below (definite assignment rule).
            return;
        }

        List<InMemoryVectorStore.Hit> hits = findPassages(notes, question, TOP_K);
        // Empty notes, or no passage shares a word with the question.
        if(hits.isEmpty()) {
            System.out.println("No passage in " + file + " matches \"" + question + "\".");
            return;
        }
        // %n = the platform's newline; %.3f = 3 decimal places; %s = string; %d = integer.
        System.out.printf("Top %d passages for \"%s\" in %s:%n%n", hits.size(), question, file);
        for (int i = 0; i < hits.size(); i++) {
            InMemoryVectorStore.Hit hit = hits.get(i);
            Chunk c = hit.chunk();
            // i + 1: people count from 1. start-end are the [start, end) offsets: where in the
            // file the passage came from (an early citation). strip() trims the edges for
            // display only; the stored chunk is unchanged.
            System.out.printf("[%d] score %.3f, chars %d-%d%n%s%n%n",
                    i + 1, hit.score(), c.start(), c.end(), c.text().strip());
        }
    }

    // The logic, kept free of files and printing so tests can call it directly.
    // Returns at most k hits, best first; can be fewer (or none) after the score filter.
    static List<InMemoryVectorStore.Hit> findPassages(String notes, String question, int k) {
        // The one line that picks the embedder: Gemini replaces FakeEmbedder in Phase 2.
        InMemoryVectorStore store = new InMemoryVectorStore(new FakeEmbedder());
        store.addAll(new TextChunker(CHUNK_SIZE, CHUNK_OVERLAP).chunk(notes));
        // The filter runs after the top-k cut, so the result may hold fewer than k hits.
        return store.search(question, k).stream()
                .filter(hit -> hit.score() > 0.0)  // no shared words = not an answer
                .toList();
    }
}
