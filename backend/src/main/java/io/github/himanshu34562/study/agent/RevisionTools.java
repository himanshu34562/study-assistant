package io.github.himanshu34562.study.agent;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The tools for the revision list. There is deliberately none that deletes: everything the agent
 * can do here can be undone with one click.
 */
final class RevisionTools {

    private static final int LIST_LIMIT = 50;

    private RevisionTools() {}

    record AddArguments(@NotBlank @Size(max = RevisionController.TOPIC_LENGTH) String topic,
            @Size(max = RevisionController.NOTE_LENGTH) String note) {}

    @Component
    static class Add implements AgentTool<AddArguments> {

        private final RevisionRepository items;

        Add(RevisionRepository items) {
            this.items = items;
        }

        @Override
        public String name() {
            return "add_to_revision_list";
        }

        @Override
        public String description() {
            return "Adds one topic to the student's revision list. Only when the student asks for it.";
        }

        @Override
        public Map<String, Object> parameters() {
            return Schema.object(Map.of("topic", Schema.string("Short name of the topic"),
                    "note", Schema.string("Optional: what to look at, for example the file and page")), "topic");
        }

        @Override
        public Class<AddArguments> arguments() {
            return AddArguments.class;
        }

        @Override
        public String run(AgentRun run, AddArguments a) {
            String topic = a.topic().strip();
            if (items.add(run.userId(), topic, a.note() == null ? "" : a.note().strip()).isEmpty()) {
                return "\"" + topic + "\" was already on the list.";
            }
            run.changed("Added to your revision list: " + topic, null);
            return "Added \"" + topic + "\".";
        }
    }

    record NoArguments() {}

    @Component
    static class ListItems implements AgentTool<NoArguments> {

        private final RevisionRepository items;

        ListItems(RevisionRepository items) {
            this.items = items;
        }

        @Override
        public String name() {
            return "list_revision_items";
        }

        @Override
        public String description() {
            return "Shows what is still open on the student's revision list, newest first, with numbers.";
        }

        @Override
        public Map<String, Object> parameters() {
            return Schema.object(Map.of());
        }

        @Override
        public Class<NoArguments> arguments() {
            return NoArguments.class;
        }

        @Override
        public String run(AgentRun run, NoArguments a) {
            List<RevisionItem> open = items.find(run.userId(), LIST_LIMIT).stream().filter(item -> !item.done()).toList();
            run.showed(open);
            run.looked("Looked at your revision list");
            StringBuilder text = new StringBuilder(open.isEmpty() ? "The list is empty." : "");
            for (int i = 0; i < open.size(); i++) {
                RevisionItem item = open.get(i);
                text.append(i + 1).append(". ").append(item.topic())
                        .append(item.note().isEmpty() ? "" : " (" + item.note() + ")").append('\n');
            }
            return text.toString();
        }
    }

    record DoneArguments(@NotNull Integer item) {}

    @Component
    static class MarkDone implements AgentTool<DoneArguments> {

        private final RevisionRepository items;

        MarkDone(RevisionRepository items) {
            this.items = items;
        }

        @Override
        public String name() {
            return "mark_revision_item_done";
        }

        @Override
        public String description() {
            return "Marks one item of the revision list as done. Call list_revision_items first to get its number. "
                    + "Only when the student says they have revised it.";
        }

        @Override
        public Map<String, Object> parameters() {
            return Schema.object(Map.of("item", Schema.integer("Number from list_revision_items", 1, LIST_LIMIT)), "item");
        }

        @Override
        public Class<DoneArguments> arguments() {
            return DoneArguments.class;
        }

        @Override
        public String run(AgentRun run, DoneArguments a) {
            RevisionItem item = run.revisionItem(a.item());
            if (items.setDone(run.userId(), item.id(), true).isEmpty()) {
                throw new ToolException("This item is no longer on the list.");
            }
            run.changed("Marked as done: " + item.topic(), null);
            return "Marked \"" + item.topic() + "\" as done.";
        }
    }
}
