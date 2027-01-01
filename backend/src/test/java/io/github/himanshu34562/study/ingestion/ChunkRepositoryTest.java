package io.github.himanshu34562.study.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import io.github.himanshu34562.study.TestcontainersConfiguration;
import io.github.himanshu34562.study.common.ai.FakeEmbedder;
import io.github.himanshu34562.study.warmup.InMemoryVectorStore;

/** Chunk storage and vector search on a real pgvector. Rows are rolled back after each test. */
@SpringBootTest
@AutoConfigureMockMvc  // same settings as the other integration tests, so they share one context
@Import(TestcontainersConfiguration.class)
@Transactional
class ChunkRepositoryTest {

    private static final List<Chunk> NOTES = List.of(
            chunk(0, "photosynthesis happens in leaves"),
            chunk(1, "tcp handshake uses syn and ack"),
            chunk(2, "udp has no handshake at all"),
            chunk(3, "binary search runs in log time"));

    @Autowired
    private ChunkRepository chunks;

    @Autowired
    private JdbcTemplate jdbc;

    private final FakeEmbedder embedder = new FakeEmbedder();
    private UUID document;

    @BeforeEach
    void createDocument() {
        document = newDocument();
        save(document, NOTES);
    }

    @Test
    void searchAgreesWithTheInMemoryReference() {
        InMemoryVectorStore reference = new InMemoryVectorStore(embedder);
        reference.addAll(NOTES);
        List<InMemoryVectorStore.Hit> expected = reference.search("how does the tcp handshake work", 2);

        List<ChunkHit> hits = search(List.of(document), "how does the tcp handshake work", 2);

        assertThat(hits).extracting(ChunkHit::index)
                .isEqualTo(expected.stream().map(h -> h.chunk().index()).toList());
        assertThat(hits.getFirst().score()).isCloseTo(expected.getFirst().score(), within(1e-6));
        assertThat(hits.getFirst().content()).isEqualTo("tcp handshake uses syn and ack");
    }

    @Test
    void searchStaysInsideTheGivenDocumentsAndModel() {
        UUID other = newDocument();
        save(other, List.of(chunk(0, "tcp handshake")));

        assertThat(search(List.of(document), "tcp handshake", 10)).extracting(ChunkHit::documentId)
                .containsOnly(document);
        assertThat(search(List.of(), "tcp handshake", 10)).isEmpty();
        assertThat(chunks.search(List.of(document), "another-model", embedder.embedQuery("tcp"), 10)).isEmpty();
    }

    @Test
    void savingAgainReplacesInsteadOfDuplicating() {
        save(document, List.of(chunk(1, "new text")));

        assertThat(contents()).hasSize(4).contains("new text").doesNotContain(NOTES.get(1).text());

        chunks.deleteFrom(document, 1);
        assertThat(contents()).containsExactly("photosynthesis happens in leaves");
    }

    @Test
    void knownTextsGiveTheirVectorBackExactly() {
        String known = Sha256.hex(NOTES.get(2).text());

        Map<String, float[]> found = chunks.findVectors(embedder.modelName(), List.of(known, Sha256.hex("never seen")));

        assertThat(found).containsOnlyKeys(known);
        assertThat(found.get(known)).containsExactly(embedder.embedOne(NOTES.get(2).text()));
        assertThat(chunks.findVectors("another-model", List.of(known))).isEmpty();
    }

    private List<String> contents() {
        return jdbc.queryForList("SELECT content FROM chunks WHERE document_id = ? ORDER BY chunk_index",
                String.class, document);
    }

    @Test
    void cosineOrderingCanUseTheHnswIndex() {
        // A tiny table is faster to scan, so forbid that and check the index fits the query.
        jdbc.execute("SET LOCAL enable_seqscan = off");
        String plan = String.join("\n", jdbc.queryForList(
                "EXPLAIN SELECT chunk_index FROM chunks ORDER BY embedding <=> ?::vector LIMIT 3",
                String.class, ChunkRepository.toVectorText(embedder.embedQuery("tcp"))));

        assertThat(plan).contains("chunks_embedding_hnsw_idx");
    }

    private void save(UUID documentId, List<Chunk> list) {
        chunks.saveAll(documentId, embedder.modelName(), list,
                embedder.embed(list.stream().map(Chunk::text).toList()));
    }

    private List<ChunkHit> search(List<UUID> documents, String question, int k) {
        return chunks.search(documents, embedder.modelName(), embedder.embedQuery(question), k);
    }

    private UUID newDocument() {
        UUID owner = jdbc.queryForObject("INSERT INTO users (email, password_hash) VALUES (?, 'x') RETURNING id",
                UUID.class, UUID.randomUUID() + "@example.com");
        return jdbc.queryForObject("""
                INSERT INTO documents (id, owner_id, filename, content_type, size_bytes, sha256, storage_key)
                VALUES (uuidv7(), ?, 'a.pdf', 'application/pdf', 1, 'x', ?) RETURNING id""",
                UUID.class, owner, UUID.randomUUID().toString());
    }

    private static Chunk chunk(int index, String text) {
        return new Chunk(index, text, 0, text.length());
    }
}
