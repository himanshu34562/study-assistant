package io.github.himanshu34562.study.ingestion;


import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


/**
 * Splits text into fixed-size character chunks with overlap.
 *
 * Each new chunk starts up to 'overlap' characters before the previous one ended, so it repeats
 * that text. A sentence cut at a boundary then appears whole in at least one chunk, which helps
 * retrieval in RAG. Cuts are moved to a space when one is near, so words stay whole.
 *
 * Example, size=10, overlap=3 on "abcdefghijklmnopqrstuvwxyz":
 * [0,10) "abcdefghij", [7,17) "hijklmnopq", [14,24) "opqrstuvwx", [21,26) "vwxyz".
 *
 * Configured once, then reusable for any number of texts (no state changes after
 * construction), so one instance can be shared, later as a Spring bean.
 * 'final': cannot be subclassed; a different strategy would be a new class behind an interface.
 * Counts characters, not tokens: the exact tokenizer belongs to the model, and our chunks are far
 * below the embedding model's input limit anyway.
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
        int start = 0;
        while (start < text.length()) {
            // Clamp to the end of the text: the last chunk may be shorter than 'size'.
            int end = Math.min(start + size, text.length());
            if (end < text.length()) {
                end = cutBetweenWords(text, start, end);
            }
            // chunks.size() before add() is the next index (0, 1, 2, ...).
            chunks.add(new Chunk(chunks.size(), text.substring(start, end), start, end));
            // This chunk reached the end of the text. Another one would be made only of overlap
            // (e.g. 10 chars, size 10, overlap 3 would add [7,10)).
            if (end == text.length()) {
                break;
            }
            start = nextStart(text, end);
        }
        // Unmodifiable copy: callers get UnsupportedOperationException if they try to change it.
        return List.copyOf(chunks);
    }

    /**
     * Chunks each page on its own, so every chunk has exactly one page to cite. The index runs on
     * across pages; blank pages give no chunks.
     */
    public List<Chunk> chunkPages(List<PageText> pages) {
        List<Chunk> chunks = new ArrayList<>();
        for (PageText page : pages) {
            if (page.text().isBlank()) {
                continue;
            }
            for (Chunk c : chunk(page.text())) {
                chunks.add(new Chunk(chunks.size(), page.number(), c.text(), c.start(), c.end()));
            }
        }
        return List.copyOf(chunks);
    }

    // Moves 'end' back to the nearest space, but not past the middle of the chunk (one very long
    // word would otherwise give tiny chunks) and never into the overlap (we must move forward).
    private int cutBetweenWords(String text, int start, int end) {
        int floor = start + Math.max(overlap + 1, size / 2);
        for (int cut = end; cut >= floor; cut--) {
            if (Character.isWhitespace(text.charAt(cut))) {
                return cut;
            }
        }
        // No space near. At least don't cut between the two halves of an emoji (surrogate pair).
        return splitsPair(text, end) && end - 1 >= floor ? end - 1 : end;
    }

    // 'overlap' characters back from the last end, then forward to the start of a word if that
    // lands inside one. Always after the previous start, because end > previous start + overlap.
    private int nextStart(String text, int end) {
        int start = end - overlap;
        if (splitsPair(text, start)) {
            start++;
        }
        if (Character.isWhitespace(text.charAt(start)) || Character.isWhitespace(text.charAt(start - 1))) {
            return skipSpaces(text, start);
        }
        for (int i = start; i < end; i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return skipSpaces(text, i);
            }
        }
        return overlap == 0 || !Character.isWhitespace(text.charAt(end)) ? start : skipSpaces(text, end);
    }

    // First non-space position from 'from' on; stays at 'from' if only spaces are left, so the
    // text is still covered to its end.
    private static int skipSpaces(String text, int from) {
        for (int i = from; i < text.length(); i++) {
            if (!Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return from;
    }

    private static boolean splitsPair(String text, int position) {
        return Character.isHighSurrogate(text.charAt(position - 1)) && Character.isLowSurrogate(text.charAt(position));
    }
}
