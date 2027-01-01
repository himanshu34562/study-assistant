package io.github.himanshu34562.study.ingestion;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.tika.exception.EncryptedDocumentException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.parser.microsoft.OfficeParser;
import org.apache.tika.parser.microsoft.ooxml.OOXMLParser;
import org.apache.tika.parser.pdf.PDFParser;
import org.springframework.stereotype.Component;

/**
 * Text of a PDF, PPT or PPTX, page by page (Apache Tika). Uploaded files are untrusted, so there
 * are two limits: how much text may come out, and how long parsing may take.
 */
@Component
class TextExtractor {

    private final IngestionProperties properties;

    TextExtractor(IngestionProperties properties) {
        this.properties = properties;
    }

    /** Opens the file. Called on the parsing thread, which also closes it. */
    interface Source {
        InputStream open() throws IOException;
    }

    /** All pages, blank ones included. Throws IngestionException with a message for the user. */
    List<PageText> extract(Source source, String contentType) throws InterruptedException {
        // A separate thread, because a parser stuck on a broken file can't be stopped from inside.
        FutureTask<List<PageText>> task = new FutureTask<>(() -> parse(source, contentType));
        Thread.ofPlatform().name("extract").daemon().start(task);
        try {
            return task.get(properties.extractTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IngestionException("Reading this file took too long.", e);
        } catch (ExecutionException e) {  // whatever parse threw, OutOfMemoryError included
            throw translate(e.getCause());
        } finally {
            task.cancel(true);  // after a timeout: interrupt the parser; otherwise does nothing
        }
    }

    private List<PageText> parse(Source source, String contentType) throws Exception {
        PageCollector collector = new PageCollector(properties.maxTextChars());
        try (InputStream file = source.open(); TikaInputStream in = TikaInputStream.get(file)) {
            parserFor(contentType).parse(in, collector, new Metadata(), new ParseContext());
        }
        return collector.pages();
    }

    // The type was detected from the file's own bytes at upload, so there is nothing to guess here.
    private static Parser parserFor(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> new PDFParser();
            case "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> new OOXMLParser();
            case "application/vnd.ms-powerpoint" -> new OfficeParser();
            default -> throw new IllegalArgumentException("No parser for " + contentType);
        };
    }

    private IngestionException translate(Throwable cause) {
        for (Throwable t = cause; t != null; t = t.getCause()) {  // Tika sometimes wraps the real one
            if (t instanceof PageCollector.TooMuchTextException) {
                return new IngestionException("This file has too much text (limit: "
                        + properties.maxTextChars() + " characters).", cause);
            }
            if (t instanceof EncryptedDocumentException) {
                return new IngestionException("This file is password protected.", cause);
            }
        }
        return new IngestionException("This file could not be read. It may be damaged.", cause);
    }
}
