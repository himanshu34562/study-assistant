-- V9: one summary per document, kept because writing one uses a lot of AI quota.
CREATE TABLE summaries (
    document_id uuid        PRIMARY KEY REFERENCES documents (id) ON DELETE CASCADE,
    version     text        NOT NULL,  -- of the prompt; another version = write it again
    content     text        NOT NULL,  -- [n] = the n-th page that has text
    model       text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
