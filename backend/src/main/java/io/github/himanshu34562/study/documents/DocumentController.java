package io.github.himanshu34562.study.documents;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * /documents: upload, list and fetch your own documents. Locked by SecurityConfig, so the Jwt
 * is always present; its sub is the owner id. The owner id never comes from the request body or
 * URL, so a user can't act on someone else's documents by editing a request.
 */
@RestController
@RequestMapping("/documents")
class DocumentController {

    private final DocumentService service;

    DocumentController(DocumentService service) {
        this.service = service;
    }

    // POST /documents (multipart/form-data, part "file") -> 202 Accepted + Location.
    // 202, not 201: the file is saved, but processing (extract, chunk, embed) happens in the
    // background; status starts at UPLOADED and the client polls or gets notified.
    @PostMapping
    ResponseEntity<DocumentResponse> upload(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "file", required = false) MultipartFile file) {
        Document document = service.upload(ownerId(jwt), file);
        return ResponseEntity.accepted()
                .location(URI.create("/documents/" + document.id()))
                .body(DocumentResponse.of(document));
    }

    // GET /documents?limit=20&before=<id> -> newest first. nextBefore is the cursor for the next
    // page (null on the last page). limit is checked by method validation: 1..100, else 400.
    @GetMapping
    DocumentPage list(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
            @RequestParam(required = false) UUID before) {
        List<DocumentResponse> items = service.list(ownerId(jwt), before, limit).stream()
                .map(DocumentResponse::of)
                .toList();
        UUID nextBefore = items.size() == limit ? items.getLast().id() : null;
        return new DocumentPage(items, nextBefore);
    }

    // GET /documents/{id} -> 200, or 404 if it doesn't exist or isn't yours.
    @GetMapping("/{id}")
    DocumentResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return DocumentResponse.of(service.get(ownerId(jwt), id));
    }

    // POST /documents/{id}/retry -> 202; 409 unless it is FAILED. For failures that pass by
    // themselves, such as a used-up AI quota.
    @PostMapping("/{id}/retry")
    ResponseEntity<DocumentResponse> retry(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.accepted().body(DocumentResponse.of(service.retry(ownerId(jwt), id)));
    }

    // DELETE /documents/{id} -> 204; 409 while it is being processed. Old answers keep the quotes
    // they cite (citations copy the text).
    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.delete(ownerId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    private static UUID ownerId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    /** What clients see of a document: no storage key (internal) and no owner id (it's theirs). */
    record DocumentResponse(UUID id, String filename, String contentType, long sizeBytes,
            String status, String failureReason, Instant createdAt) {

        static DocumentResponse of(Document d) {
            return new DocumentResponse(d.id(), d.filename(), d.contentType(), d.sizeBytes(),
                    d.status(), d.failureReason(), d.createdAt());
        }
    }

    /** One page of the list. */
    record DocumentPage(List<DocumentResponse> items, UUID nextBefore) {}
}
