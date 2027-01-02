-- Phase 5: documents are processed by consumers of a RabbitMQ queue, possibly in another process.

-- When RabbitMQ confirmed that it has the message for this document. NULL = not sent yet, so an
-- upload whose message was lost (crash, broker down) is found and sent again. This is the
-- "transactional outbox" idea with the documents table itself as the outbox.
ALTER TABLE documents ADD COLUMN queued_at timestamptz;

-- Which try this is, and since when. A worker may finish a document only with the number it got
-- when it took it, so one that was presumed dead can't overwrite its successor's result.
ALTER TABLE documents ADD COLUMN attempt integer NOT NULL DEFAULT 0;
ALTER TABLE documents ADD COLUMN claimed_at timestamptz;
