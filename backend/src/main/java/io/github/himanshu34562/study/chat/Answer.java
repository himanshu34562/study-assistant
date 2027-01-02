package io.github.himanshu34562.study.chat;

import java.util.List;

/** A finished answer, before it is stored in a conversation. */
public record Answer(String text, List<Citation> citations, String model) {}
