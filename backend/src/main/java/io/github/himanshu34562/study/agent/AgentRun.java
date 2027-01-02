package io.github.himanshu34562.study.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.github.himanshu34562.study.ingestion.Passage;

/**
 * What one request has gathered so far. Tools get the user from here, never from the model, so no
 * prompt can make them touch someone else's data. Used by one thread.
 */
final class AgentRun {

    /** The model sees small numbers instead of ids: shorter, and a wrong one is easy to notice. */
    record Doc(UUID id, String filename) {}

    /** What was done, for the user. quizId only when a quiz was made. */
    record Step(String text, UUID quizId) {}

    private final UUID userId;
    private final List<Doc> documents;
    private final List<Passage> sources = new ArrayList<>();
    private final List<Step> steps = new ArrayList<>();
    private final List<String> attachments = new ArrayList<>();
    private List<RevisionItem> revisionItems = List.of();
    private boolean changed;

    AgentRun(UUID userId, List<Doc> documents) {
        this.userId = userId;
        this.documents = documents;
    }

    UUID userId() {
        return userId;
    }

    List<Doc> documents() {
        return documents;
    }

    /** number as in the list of documents, from 1. */
    Doc document(int number) {
        if (number < 1 || number > documents.size()) {
            throw new ToolException("There is no document " + number + ". Use a number from the list of documents.");
        }
        return documents.get(number - 1);
    }

    /** The passage's source number, the same one if it was found before. */
    int source(Passage passage) {
        for (int i = 0; i < sources.size(); i++) {
            Passage known = sources.get(i);
            if (known.documentId().equals(passage.documentId()) && known.page() == passage.page()
                    && known.text().equals(passage.text())) {
                return i + 1;
            }
        }
        sources.add(passage);
        return sources.size();
    }

    List<Passage> sources() {
        return sources;
    }

    void showed(List<RevisionItem> items) {
        revisionItems = items;
    }

    /** number as list_revision_items showed it in this run. */
    RevisionItem revisionItem(int number) {
        if (number < 1 || number > revisionItems.size()) {
            throw new ToolException("There is no item " + number + ". Call list_revision_items first and use its numbers.");
        }
        return revisionItems.get(number - 1);
    }

    /** A step that only looked something up. */
    void looked(String text) {
        steps.add(new Step(text, null));
    }

    /** A step that left something behind: a quiz, a list entry. */
    void changed(String text, UUID quizId) {
        steps.add(new Step(text, quizId));
        changed = true;
    }

    /** Text the user gets word for word below the model's answer. */
    void attach(String text) {
        attachments.add(text);
        changed = true;
    }

    /** Did this run produce something the user should hear about even if the model fails later? */
    boolean hasResults() {
        return changed;
    }

    List<Step> steps() {
        return steps;
    }

    List<String> attachments() {
        return attachments;
    }
}
