package io.github.himanshu34562.study.chat;

import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import io.github.himanshu34562.study.ingestion.Passage;

/**
 * Numbered sources in a prompt, and the [1], [2] that come back. Used by the agent too. Plain
 * functions: no network, no database.
 */
public final class Citations {

    private static final Pattern MARKER = Pattern.compile("\\s?\\[(\\d{1,3}(?:\\s*,\\s*\\d{1,3})*)]");
    private static final int SNIPPET_LENGTH = 300;

    private Citations() {}

    /** "[1] file, page 3", then the text, for each passage; the first one gets this number. */
    public static String sourceList(List<Passage> passages, int firstNumber) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < passages.size(); i++) {
            Passage p = passages.get(i);
            text.append('[').append(firstNumber + i).append("] ").append(p.filename()).append(", page ")
                    .append(p.page()).append('\n').append(p.text()).append("\n\n");
        }
        return text.toString();
    }

    /** For earlier answers: their numbers belong to the sources of that time. */
    public static String remove(String text) {
        return MARKER.matcher(text).replaceAll("");
    }

    /**
     * Keeps the markers that point to a real source, deletes invented ones, and lists the sources
     * used. "[1, 3]" becomes "[1][3]", so clients have one form to deal with.
     */
    public static Answer read(String reply, List<Passage> passages, String model) {
        TreeSet<Integer> used = new TreeSet<>();
        String text = MARKER.matcher(reply).replaceAll(match -> {
            String kept = numbers(match.group(1)).stream().filter(n -> n >= 1 && n <= passages.size())
                    .peek(used::add).map(n -> "[" + n + "]").collect(Collectors.joining());
            String space = Character.isWhitespace(match.group().charAt(0)) && !kept.isEmpty()
                    ? match.group().substring(0, 1) : "";
            return Matcher.quoteReplacement(space + kept);
        });
        List<Citation> citations = used.stream().map(n -> {
            Passage p = passages.get(n - 1);
            return new Citation(n, p.documentId(), p.filename(), p.page(), shorten(p.text(), SNIPPET_LENGTH));
        }).toList();
        return new Answer(text.strip(), citations, model);
    }

    private static List<Integer> numbers(String list) {
        return Pattern.compile("\\s*,\\s*").splitAsStream(list).map(Integer::valueOf).toList();
    }

    public static String shorten(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        // One less if that would cut an emoji in half.
        return text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max) + "…";
    }
}
