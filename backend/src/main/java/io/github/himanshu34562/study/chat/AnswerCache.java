package io.github.himanshu34562.study.chat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Remembers answers for a day, so that the same question doesn't cost AI quota twice. Nothing has
 * to be deleted when documents change: the key contains the library version, so a new document
 * simply means a new key. A cache is never needed, so every problem counts as "not found".
 */
@Component
class AnswerCache {

    private static final Logger log = LoggerFactory.getLogger(AnswerCache.class);
    private static final Duration TTL = Duration.ofDays(1);

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    AnswerCache(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    /** The user is part of the key: an answer quotes private documents. */
    String key(UUID userId, String libraryVersion, String question) {
        String normal = question.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return "answer:" + userId + ":" + sha256(RagPrompt.VERSION + "\n" + libraryVersion + "\n" + normal);
    }

    Optional<Answer> get(String key) {
        try {
            String stored = redis.opsForValue().get(key);
            return stored == null ? Optional.empty() : Optional.of(json.readValue(stored, Answer.class));
        } catch (DataAccessException | JacksonException e) {
            log.warn("Answer cache not readable: {}", e.getMessage());
            return Optional.empty();
        }
    }

    void put(String key, Answer answer) {
        try {
            redis.opsForValue().set(key, json.writeValueAsString(answer), TTL);
        } catch (DataAccessException | JacksonException e) {
            log.warn("Answer cache not writable: {}", e.getMessage());
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("every Java has SHA-256", e);
        }
    }
}
