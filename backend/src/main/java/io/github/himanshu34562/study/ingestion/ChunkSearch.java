package io.github.himanshu34562.study.ingestion;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.documents.DocumentProcessing;

/**
 * This module's search API, used by the chat module. Finds the passages of a user's own READY
 * documents that are closest in meaning to a question.
 */
@Service
public class ChunkSearch {

    private final DocumentProcessing documents;
    private final EmbeddingProvider embedder;
    private final ChunkRepository chunks;

    ChunkSearch(DocumentProcessing documents, EmbeddingProvider embedder, ChunkRepository chunks) {
        this.documents = documents;
        this.embedder = embedder;
        this.chunks = chunks;
    }

    public List<Passage> search(UUID ownerId, String question, int k) {
        return search(ownerId, question, k, null);
    }

    /** documentId limits the search to one document; null = all of them. */
    public List<Passage> search(UUID ownerId, String question, int k, UUID documentId) {
        Map<UUID, String> ready = documents.readyDocuments(ownerId);
        if (documentId != null) {
            ready.keySet().retainAll(List.of(documentId));
        }
        if (ready.isEmpty()) {
            return List.of();  // and no AI call
        }
        return chunks.search(ready.keySet(), embedder.modelName(), embedder.embedQuery(question), k).stream()
                .map(hit -> new Passage(hit.documentId(), ready.get(hit.documentId()), hit.page(), hit.index(),
                        hit.content(), hit.score()))
                .toList();
    }

    /** Changes whenever a search could give different results: another READY document, another model. */
    public String libraryVersion(UUID ownerId) {
        return Sha256.hex(embedder.modelName() + documents.readyDocuments(ownerId).keySet().stream().sorted().toList());
    }
}
