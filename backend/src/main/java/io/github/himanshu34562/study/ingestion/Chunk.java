package io.github.himanshu34562.study.ingestion;

import java.util.Objects;

/**
 * One piece of a larger text, produced by TextChunker. Later it is embedded and searched.
 *
 * A record: an immutable data carrier. The compiler generates private final fields,
 * a constructor taking all five values, getters named after the fields (index(), page(),
 * text(), start(), end()), value-based equals/hashCode, and toString() like
 * "Chunk[index=0, page=1, text=hello, start=10, end=15]".
 * Immutable means it is safe to share between threads (ingestion runs in the background).
 *
 * index: position of this chunk in the list (0, 1, 2, ...).
 * page: page or slide the text came from, counted from 1; citations show it.
 * start/end: half-open range [start, end) in that page's text, like C++ iterators and
 * String.substring(start, end). Invariant: text equals source.substring(start, end),
 * which later lets a citation point at exact characters.
 */
public record Chunk(int index, int page, String text, int start, int end) {
    // Compact constructor: no parameter list. It runs before the fields are assigned,
    // and throwing here means an invalid Chunk can never exist (no setters to bypass it).
    public Chunk{
        // Throws NullPointerException with this message if text is null.
        Objects.requireNonNull(
            text, "text must not be null"
        );
        if(index < 0){
            throw new IllegalArgumentException("index must be >= 0, got " + index);
        }
        if (page < 1) {
            throw new IllegalArgumentException("page must be >= 1, got " + page);
        }
        // end must be strictly greater than start: empty chunks are not allowed.
        if(start < 0 || end <= start) {
            throw new IllegalArgumentException("need 0 <= start < end, got start=" + start + ", end=" + end);
        }
        // Keeps text and offsets consistent with each other.
        if(text.length() != end - start) {
            throw new IllegalArgumentException("text length " + text.length() + " must equal end - start = " + (end - start));
        }
    }
    // For plain text without pages: everything is on page 1.
    public Chunk(int index, String text, int start, int end) {
        this(index, 1, text, start, end);
    }

    // Extra method on a record: computed from start/end, not stored, so it can't go stale.
    public int length() {
        return end - start;
    }
}
