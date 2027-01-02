package io.github.himanshu34562.study.ingestion;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** All SQL for the chunks table, including vector search. */
@Repository
class ChunkRepository {

    private final JdbcTemplate jdbc;

    ChunkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stores one batch, all or nothing. Storing the same chunk again replaces it (ON CONFLICT), so
     * processing a document twice can't create duplicates.
     */
    @Transactional
    void saveAll(UUID documentId, String model, List<Chunk> chunks, List<float[]> vectors) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException(chunks.size() + " chunks but " + vectors.size() + " vectors");
        }
        List<Object[]> rows = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            rows.add(new Object[] {documentId, c.index(), c.page(), c.start(), c.end(), c.text(),
                    toVectorText(vectors.get(i)), model, Sha256.hex(c.text())});
        }
        jdbc.batchUpdate("""
                INSERT INTO chunks (document_id, chunk_index, page, start_offset, end_offset, content,
                                    embedding, embedding_model, content_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?::vector, ?, ?)
                ON CONFLICT (document_id, chunk_index) DO UPDATE SET
                    page = excluded.page, start_offset = excluded.start_offset,
                    end_offset = excluded.end_offset, content = excluded.content,
                    embedding = excluded.embedding, embedding_model = excluded.embedding_model,
                    content_hash = excluded.content_hash""", rows);
    }

    /**
     * content hash -> vector, for texts already embedded with this model in any document. Another
     * user's rows count too: whoever asks has the text already, and only numbers derived from it
     * come back.
     */
    Map<String, float[]> findVectors(String model, Collection<String> hashes) {
        Map<String, float[]> known = new HashMap<>();
        jdbc.query("""
                SELECT DISTINCT ON (content_hash) content_hash, embedding::text AS vector
                FROM chunks WHERE content_hash = ANY (?) AND embedding_model = ?""",
                rs -> { known.put(rs.getString("content_hash"), fromVectorText(rs.getString("vector"))); },
                hashes.toArray(String[]::new), model);
        return known;
    }

    /** Removes leftovers of an earlier run that produced more chunks. */
    void deleteFrom(UUID documentId, int firstIndex) {
        jdbc.update("DELETE FROM chunks WHERE document_id = ? AND chunk_index >= ?", documentId, firstIndex);
    }

    /**
     * The k chunks closest to the query vector, among these documents and this model only.
     *
     * <p>HNSW looks at a limited number of neighbours and filters afterwards, so with many users it
     * could return fewer than k. iterative_scan makes it keep looking until k rows pass the filter.
     * SET LOCAL lasts until the transaction ends, hence @Transactional.
     */
    @Transactional(readOnly = true)
    List<ChunkHit> search(Collection<UUID> documentIds, String model, float[] query, int k) {
        jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");
        String vector = toVectorText(query);
        // <=> is cosine distance (0 = same direction), so similarity = 1 - distance.
        return jdbc.query("""
                SELECT document_id, chunk_index, page, content, 1 - (embedding <=> ?::vector) AS score
                FROM chunks
                WHERE document_id = ANY (?) AND embedding_model = ?
                ORDER BY embedding <=> ?::vector
                LIMIT ?""",
                (rs, rowNum) -> new ChunkHit(rs.getObject("document_id", UUID.class),
                        rs.getInt("chunk_index"), rs.getInt("page"), rs.getString("content"),
                        rs.getDouble("score")),
                vector, documentIds.toArray(UUID[]::new), model, vector, k);
    }

    /** All chunks of a document, in reading order. */
    List<Chunk> findAll(UUID documentId) {
        return jdbc.query("""
                SELECT chunk_index, page, content, start_offset, end_offset
                FROM chunks WHERE document_id = ? ORDER BY chunk_index""",
                (rs, rowNum) -> new Chunk(rs.getInt("chunk_index"), rs.getInt("page"), rs.getString("content"),
                        rs.getInt("start_offset"), rs.getInt("end_offset")), documentId);
    }

    static float[] fromVectorText(String text) {
        String[] numbers = text.substring(1, text.length() - 1).split(",");
        float[] vector = new float[numbers.length];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = Float.parseFloat(numbers[i]);
        }
        return vector;
    }

    // pgvector's text form: [0.1,0.2,...]. Cast with ::vector in SQL, so no extra library is needed.
    static String toVectorText(float[] vector) {
        StringBuilder text = new StringBuilder(vector.length * 12).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append(vector[i]);
        }
        return text.append(']').toString();
    }
}
