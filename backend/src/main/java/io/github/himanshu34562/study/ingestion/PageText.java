package io.github.himanshu34562.study.ingestion;

/** The text of one page (PDF) or slide (PPT, PPTX). number counts from 1, as readers do. */
public record PageText(int number, String text) {}
