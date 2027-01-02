package io.github.himanshu34562.study.agent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A stored quiz with its answers. Never send it to the browser as it is: see QuizController. */
record Quiz(UUID id, String title, Instant createdAt, List<Question> questions) {

    /** correct = index into options, from 0. The source is copied, so it survives its document. */
    record Question(int number, String question, List<String> options, int correct, String explanation,
            String filename, int page, String snippet) {}
}
