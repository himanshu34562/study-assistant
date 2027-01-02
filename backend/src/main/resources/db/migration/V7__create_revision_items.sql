-- V7: the revision list. Open items come first; done ones stay, so they can be reopened.
CREATE TABLE revision_items (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    topic      text        NOT NULL,
    note       text        NOT NULL DEFAULT '',  -- e.g. why, or which page
    done_at    timestamptz,                      -- null = still to do
    created_at timestamptz NOT NULL DEFAULT now()
);

-- A topic can be open only once per user, so an agent that repeats itself can't fill the list.
-- Also serves "my open items".
CREATE UNIQUE INDEX revision_items_open_topic_idx ON revision_items (user_id, lower(topic)) WHERE done_at IS NULL;
CREATE INDEX revision_items_user_id_id_idx ON revision_items (user_id, id DESC);
