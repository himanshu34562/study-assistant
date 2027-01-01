package io.github.himanshu34562.study.ingestion;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import io.github.himanshu34562.study.common.ai.EmbeddingProvider;
import io.github.himanshu34562.study.documents.DocumentProcessing;

/**
 * This module's search API, for the chat module in Phase 3. Finds the passages of a user's own
 * READY documents that are closest in meaning to a question.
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

    public List<ChunkHit> search(UUID ownerId, String question, int k) {
        List<UUID> ready = documents.readyDocumentIds(ownerId);
        if (ready.isEmpty()) {
            return List.of();  // and no AI call
        }
        return chunks.search(ready, embedder.modelName(), embedder.embedQuery(question), k);
    }
}
