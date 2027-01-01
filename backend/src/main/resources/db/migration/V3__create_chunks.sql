-- V3: document chunks with their embeddings, and why a document failed. Never edit after it has run.
CREATE EXTENSION IF NOT EXISTS vector;  -- pgvector: the vector type, <=> and HNSW

ALTER TABLE documents ADD COLUMN failure_reason text;  -- shown to the user; set only when FAILED

CREATE TABLE chunks (
    document_id     uuid        NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    chunk_index     integer     NOT NULL CHECK (chunk_index >= 0),
    page            integer     NOT NULL CHECK (page >= 1),     -- page or slide, for citations
    start_offset    integer     NOT NULL,                       -- [start, end) in that page's text
    end_offset      integer     NOT NULL,
    content         text        NOT NULL,
    embedding       vector(768) NOT NULL,
    embedding_model text        NOT NULL,                       -- vectors of two models never mix
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (document_id, chunk_index)                      -- storing a chunk twice replaces it
);

-- Approximate nearest-neighbour index for cosine distance (<=>).
CREATE INDEX chunks_embedding_hnsw_idx ON chunks USING hnsw (embedding vector_cosine_ops);

-- "What is still waiting?" without scanning every document.
CREATE INDEX documents_waiting_idx ON documents (id) WHERE status = 'UPLOADED';
