package io.github.himanshu34562.study.ingestion;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** GET /search?q=...&k=5: the passages themselves, without a chat model. scripts/eval.py measures this. */
@RestController
class SearchController {

    private final ChunkSearch search;

    SearchController(ChunkSearch search) {
        this.search = search;
    }

    @GetMapping("/search")
    List<Passage> search(@AuthenticationPrincipal Jwt jwt,
            @RequestParam @NotBlank @Size(max = 2000) String q,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int k) {
        return search.search(UUID.fromString(jwt.getSubject()), q, k);
    }
}
