-- V8: multiple-choice quizzes. Filename, page and text of the source are copied, as in citations (V6).
CREATE TABLE quizzes (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title      text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX quizzes_user_id_id_idx ON quizzes (user_id, id DESC);

CREATE TABLE quiz_questions (
    quiz_id     uuid    NOT NULL REFERENCES quizzes (id) ON DELETE CASCADE,
    number      integer NOT NULL,                -- 1, 2, 3...
    question    text    NOT NULL,
    options     text[]  NOT NULL CHECK (cardinality(options) = 4),
    correct     integer NOT NULL CHECK (correct BETWEEN 0 AND 3),  -- index into options, from 0
    explanation text    NOT NULL,
    filename    text    NOT NULL,
    page        integer NOT NULL,
    snippet     text    NOT NULL,
    PRIMARY KEY (quiz_id, number)
);
