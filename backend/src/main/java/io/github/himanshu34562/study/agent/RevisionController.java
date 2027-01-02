package io.github.himanshu34562.study.agent;

import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** /revision-items: the user's own buttons for the list that the agent can also add to. */
@RestController
@RequestMapping("/revision-items")
class RevisionController {

    static final int TOPIC_LENGTH = 200;
    static final int NOTE_LENGTH = 500;
    private static final int LIST_LIMIT = 200;

    private final RevisionRepository items;

    RevisionController(RevisionRepository items) {
        this.items = items;
    }

    record NewItem(@NotBlank @Size(max = TOPIC_LENGTH) String topic, @Size(max = NOTE_LENGTH) String note) {}

    record Change(@NotNull Boolean done) {}

    @GetMapping
    List<RevisionItem> list(@AuthenticationPrincipal Jwt jwt) {
        return items.find(userId(jwt), LIST_LIMIT);
    }

    /** 201, or 409 if the topic is already on the list. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    RevisionItem add(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody NewItem item) {
        return items.add(userId(jwt), item.topic().strip(), item.note() == null ? "" : item.note().strip())
                .orElseThrow(RevisionController::alreadyOpen);
    }

    @PatchMapping("/{id}")
    RevisionItem change(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Change change) {
        try {
            return items.setDone(userId(jwt), id, change.done()).orElseThrow(RevisionController::notFound);
        } catch (DuplicateKeyException e) {
            throw alreadyOpen();
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        if (!items.delete(userId(jwt), id)) {
            throw notFound();
        }
    }

    private static ResponseStatusException alreadyOpen() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This topic is already on your revision list.");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No such revision item.");
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
