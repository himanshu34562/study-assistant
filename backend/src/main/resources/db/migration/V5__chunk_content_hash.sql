-- V5: find a passage that was embedded before by its text. The chunks table is its own embedding
-- cache: the vector of the same text and model can be copied instead of paid for again.
ALTER TABLE chunks ADD COLUMN content_hash text;  -- SHA-256 of content (UTF-8), hex
UPDATE chunks SET content_hash = encode(sha256(convert_to(content, 'UTF8')), 'hex');
ALTER TABLE chunks ALTER COLUMN content_hash SET NOT NULL;

CREATE INDEX chunks_content_hash_idx ON chunks (content_hash, embedding_model);
