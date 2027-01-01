-- V6: chats. A conversation belongs to one user; its messages alternate USER, ASSISTANT.
CREATE TABLE conversations (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title      text        NOT NULL,  -- the first question, shortened
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX conversations_user_id_id_idx ON conversations (user_id, id DESC);

CREATE TABLE messages (
    id              uuid        PRIMARY KEY DEFAULT uuidv7(),  -- time-ordered: id order = chat order
    conversation_id uuid        NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    role            text        NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content         text        NOT NULL,
    model           text,       -- which model answered; null for the user's messages
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX messages_conversation_id_id_idx ON messages (conversation_id, id);

-- What [1], [2]... in an answer point to. Filename, page and text are copied, so an old answer
-- still shows its evidence when the document is processed again or removed.
CREATE TABLE citations (
    message_id  uuid    NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    number      integer NOT NULL,
    document_id uuid    REFERENCES documents (id) ON DELETE SET NULL,
    filename    text    NOT NULL,
    page        integer NOT NULL,
    snippet     text    NOT NULL,
    PRIMARY KEY (message_id, number)
);
