package io.github.himanshu34562.study.ingestion;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.springframework.stereotype.Service;

import io.github.himanshu34562.study.documents.DocumentProcessing;

/**
 * Reads the text of a user's READY document in order, where ChunkSearch picks by meaning. For
 * summaries and quizzes about a whole document. Empty for a document that isn't theirs or isn't ready.
 */
@Service
public class DocumentText {

    private final DocumentProcessing documents;
    private final ChunkRepository chunks;

    DocumentText(DocumentProcessing documents, ChunkRepository chunks) {
        this.documents = documents;
        this.chunks = chunks;
    }

    /** One passage per page that has text. */
    public List<Passage> pages(UUID ownerId, UUID documentId) {
        String filename = documents.readyDocuments(ownerId).get(documentId);
        return filename == null ? List.of() : join(documentId, filename, chunks.findAll(documentId));
    }

    /** At most max chunks, spread evenly from the first to the last. */
    public List<Passage> sample(UUID ownerId, UUID documentId, int max) {
        String filename = documents.readyDocuments(ownerId).get(documentId);
        if (filename == null) {
            return List.of();
        }
        List<Chunk> all = chunks.findAll(documentId);
        int count = Math.min(max, all.size());
        return IntStream.range(0, count)
                .mapToObj(i -> all.get(count == 1 ? 0 : i * (all.size() - 1) / (count - 1)))
                .map(c -> new Passage(documentId, filename, c.page(), c.index(), c.text(), 1)).toList();
    }

    // Neighbouring chunks overlap. Their offsets tell us how much, so no text appears twice.
    static List<Passage> join(UUID documentId, String filename, List<Chunk> chunks) {
        List<Passage> pages = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk chunk = chunks.get(i);
            Chunk before = i == 0 || chunks.get(i - 1).page() != chunk.page() ? null : chunks.get(i - 1);
            int overlap = before == null ? 0 : Math.max(0, before.end() - chunk.start());
            if (before != null && chunk.start() > before.end()) {
                text.append('\n');  // the chunker dropped white space here
            }
            text.append(chunk.text().substring(Math.min(overlap, chunk.length())));
            if (i == chunks.size() - 1 || chunks.get(i + 1).page() != chunk.page()) {
                pages.add(new Passage(documentId, filename, chunk.page(), chunk.index(), text.toString(), 1));
                text.setLength(0);
            }
        }
        return pages;
    }
}
