package io.github.himanshu34562.study.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.github.himanshu34562.study.agent.Quiz.Question;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** /quizzes: take a quiz. The agent makes them. Answers leave the server only after the user's own. */
@RestController
@RequestMapping("/quizzes")
class QuizController {

    private static final int LIST_LIMIT = 100;

    private final QuizRepository quizzes;

    QuizController(QuizRepository quizzes) {
        this.quizzes = quizzes;
    }

    record QuizView(UUID id, String title, List<QuestionView> questions) {}

    record QuestionView(int number, String question, List<String> options) {}

    /** One entry per question, in order: the index of the chosen option, or null for "no answer". */
    record Answers(@NotNull List<Integer> answers) {}

    record Result(int right, int total, List<QuestionResult> questions) {}

    record QuestionResult(int number, boolean right, int correct, String explanation, String filename, int page,
            String snippet) {}

    @GetMapping
    List<QuizRepository.Entry> list(@AuthenticationPrincipal Jwt jwt) {
        return quizzes.findNewest(userId(jwt), LIST_LIMIT);
    }

    @GetMapping("/{id}")
    QuizView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        Quiz quiz = find(jwt, id);
        return new QuizView(id, quiz.title(), quiz.questions().stream()
                .map(q -> new QuestionView(q.number(), q.question(), q.options())).toList());
    }

    /** Compares in code, so checking costs no AI call and is never wrong about what was stored. */
    @PostMapping("/{id}/check")
    Result check(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Answers given) {
        List<Question> questions = find(jwt, id).questions();
        if (given.answers().size() != questions.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send one answer for each of the "
                    + questions.size() + " questions.");
        }
        List<QuestionResult> results = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            Integer answer = given.answers().get(i);
            results.add(new QuestionResult(q.number(), answer != null && answer == q.correct(), q.correct(),
                    q.explanation(), q.filename(), q.page(), q.snippet()));
        }
        return new Result((int) results.stream().filter(QuestionResult::right).count(), results.size(), results);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        if (!quizzes.delete(userId(jwt), id)) {
            throw notFound();
        }
    }

    private Quiz find(Jwt jwt, UUID id) {
        return quizzes.find(userId(jwt), id).orElseThrow(QuizController::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No such quiz.");
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
