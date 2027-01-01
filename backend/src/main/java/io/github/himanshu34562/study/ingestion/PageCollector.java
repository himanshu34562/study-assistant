package io.github.himanshu34562.study.ingestion;

import java.util.ArrayList;
import java.util.List;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Turns Tika's output into one text per page. Tika reports a file as XHTML events (SAX: "element
 * starts", "text", "element ends"), with a div per page: class "page" for PDF, "slide-content" for
 * PPT and PPTX. Text outside those divs is ignored. For PPTX that is mostly template text
 * ("Click to edit Master text styles"), but also the speaker notes.
 */
final class PageCollector extends DefaultHandler {

    private final int maxChars;
    private final List<PageText> pages = new ArrayList<>();
    private StringBuilder current;  // null while outside a page
    private int depth;              // open elements inside the page; 0 again = the page's own end
    private int total;

    PageCollector(int maxChars) {
        this.maxChars = maxChars;
    }

    List<PageText> pages() {
        return List.copyOf(pages);
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) {
        if (current != null) {
            depth++;
            return;
        }
        String cssClass = attributes.getValue("class");
        if ("page".equals(cssClass) || "slide-content".equals(cssClass)) {
            current = new StringBuilder();
            depth = 0;
        }
    }

    @Override
    public void endElement(String uri, String localName, String qName) {
        if (current == null) {
            return;
        }
        if (depth == 0) {
            pages.add(new PageText(pages.size() + 1, clean(current.toString())));
            current = null;
            return;
        }
        depth--;
        current.append('\n');  // a paragraph, heading or table cell ended
    }

    @Override
    public void characters(char[] ch, int start, int length) throws SAXException {
        if (current == null) {
            return;
        }
        total += length;
        if (total > maxChars) {
            throw new TooMuchTextException();  // stops the parser: the only way out of a SAX parse
        }
        current.append(ch, start, length);
    }

    // Tika reports the spaces between words of some formats here.
    @Override
    public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
        characters(ch, start, length);
    }

    // One space between words, at most one line break in a row, and no control characters:
    // Postgres text can't hold the NUL character, and some PDFs contain it.
    static String clean(String raw) {
        return raw.replaceAll("[\\p{Cntrl}&&[^\\n\\r\\t]]", "")
                .replaceAll("[\\h\\t]+", " ")
                .replaceAll(" ?[\\r\\n]\\s*", "\n")
                .strip();
    }

    static final class TooMuchTextException extends SAXException {
        TooMuchTextException() {
            super("text limit reached");
        }
    }
}
