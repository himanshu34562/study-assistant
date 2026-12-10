package io.github.himanshu34562.study.warmup;


import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


/**
 * Splits text into fixed-size character chunks with overlap.
 *
 * Each new chunk starts (size - overlap) characters after the previous one, so it repeats
 * the previous chunk's last 'overlap' characters. A sentence cut at a boundary then appears
 * whole in at least one chunk, which helps retrieval in RAG.
 *
 * Example, size=10, overlap=3 on "abcdefghijklmnopqrstuvwxyz":
 * [0,10) "abcdefghij", [7,17) "hijklmnopq", [14,24) "opqrstuvwx", [21,26) "vwxyz".
 *
 * Configured once, then reusable for any number of texts (no state changes after
 * construction), so one instance can be shared, later as a Spring bean.
 * 'final': cannot be subclassed; a different strategy would be a new class behind an interface.
 * Counts characters, not words or tokens (good enough for the warmup; revisit in Phase 2).
 */
public final class TextChunker {
    private final int size;     // max characters per chunk
    private final int overlap;  // characters repeated from the previous chunk

    // Rejects bad settings up front. Without these checks, overlap >= size would make
    // step <= 0 and chunk() would loop forever instead of failing loudly.
    public TextChunker(int size , int overlap) {
        if(size <= 0) {
            throw new IllegalArgumentException("size must be > 0, got " + size);
        }
        if(overlap < 0 || overlap >= size) {
            throw new IllegalArgumentException("need 0 <= overlap < size, got overlap=" + overlap + ", size=" + size);
        }
        // 'this.size' is the field; plain 'size' is the constructor parameter that shadows it.
        this.size = size;
        this.overlap = overlap;
    }
    /**
     * Returns the chunks of 'text' in order, as a read-only list.
     * Empty text gives an empty list (nothing to embed); null throws NullPointerException.
     */
    public List<Chunk> chunk(String text) {
        Objects.requireNonNull(text , "text must not be null");
        // Declared as the List interface, built as an ArrayList (growable array, like std::vector).
        List<Chunk> chunks = new ArrayList<>();
        int step = size - overlap; // always >= 1, guaranteed by the constructor
        for(int start = 0; start < text.length(); start += step) {
            // Clamp to the end of the text: the last chunk may be shorter than 'size'.
            int end = Math.min(start + size, text.length());
            // chunks.size() before add() is the next index (0, 1, 2, ...).
            // substring(start, end) copies chars [start, end), matching Chunk's half-open range.
            chunks.add(new Chunk(chunks.size(), text.substring(start, end), start, end));
            // This chunk reached the end of the text. Another iteration would make a chunk
            // made only of overlap (e.g. 10 chars, size 10, overlap 3 would add [7,10)).
            if(end == text.length()) {
                break;
            }
        }
        // Unmodifiable copy: callers get UnsupportedOperationException if they try to change it.
        return List.copyOf(chunks);
    }
}
