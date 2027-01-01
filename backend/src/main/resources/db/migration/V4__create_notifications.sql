-- V4: one row per thing the user should hear about. Stored as well as pushed, so that someone who
-- was offline still sees it. Never edit after it has run anywhere.
CREATE TABLE notifications (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),  -- time-ordered; also the SSE event id
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    type        text        NOT NULL CHECK (type IN ('DOCUMENT_READY', 'DOCUMENT_FAILED')),
    document_id uuid        NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    message     text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);

-- Serves "my newest notifications" and "mine after this id" (replay after a reconnect).
CREATE INDEX notifications_user_id_id_idx ON notifications (user_id, id DESC);
