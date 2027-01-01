-- V2: uploaded documents. One row per file; the bytes live on disk (decision D4), the row holds
-- what the app needs to find, list and later process them. Never edit after it has run anywhere.
CREATE TABLE documents (
    id           uuid        PRIMARY KEY,               -- uuidv7(), fetched before insert (it names the file)
    owner_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    filename     text        NOT NULL,                  -- as the user named it; display only, never a path
    content_type text        NOT NULL,                  -- detected from the file's bytes, not the client's claim
    size_bytes   bigint      NOT NULL CHECK (size_bytes > 0),
    sha256       text        NOT NULL,                  -- hex digest; lets Phase 2 skip identical files
    storage_key  text        NOT NULL UNIQUE,           -- path under app.storage.dir: <owner_id>/<id>
    status       text        NOT NULL DEFAULT 'UPLOADED'
                 CHECK (status IN ('UPLOADED', 'PROCESSING', 'READY', 'FAILED')),
    created_at   timestamptz NOT NULL DEFAULT now()
);

-- Serves "my documents, newest first" and its keyset pagination (WHERE owner_id = ? AND id < ?
-- ORDER BY id DESC): uuidv7 ids are time-ordered, so id order is upload order.
CREATE INDEX documents_owner_id_id_idx ON documents (owner_id, id DESC);
