package io.github.himanshu34562.study.common.ai;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline stand-in, always the same reply for the same input:
 * <ul>
 * <li>asked for a summary, it gives one with a single point;
 * <li>normally it repeats the last line it was asked and claims source 1;
 * <li>"/tool_name {"json": "arguments"}" as the last line makes it call that tool, if it has it;
 * <li>when a tool call is required, it calls the first tool with made-up arguments that fit its schema.
 * </ul>
 */
public final class FakeChat implements ChatProvider {

    private static final Pattern COMMAND = Pattern.compile("/(\\w+)\\s*(\\{.*})?");
    private static final JsonMapper JSON = new JsonMapper();

    @Override
    public ChatResult chat(List<Message> messages, List<ToolSpec> tools, ToolUse use) {
        Message last = messages.getLast();
        if (last.role() == Role.TOOL) {
            return answer(last.toolResults().getLast().text());
        }
        if (use == ToolUse.REQUIRED) {
            ToolSpec tool = tools.getFirst();
            return call(tool.name(), object(tool.parameters(), ""));
        }
        if (tools.isEmpty() && last.text().contains("Summarize the sources")) {
            return new ChatResult("Fake summary\n- point [1]", "fake-chat", false);
        }
        Matcher command = COMMAND.matcher(lastLine(last.text()));
        if (use == ToolUse.AUTO && command.matches()
                && tools.stream().anyMatch(tool -> tool.name().equals(command.group(1)))) {
            return call(command.group(1), command.group(2) == null ? Map.of()
                    : JSON.readValue(command.group(2), new TypeReference<Map<String, Object>>() {}));
        }
        return answer(last.text());
    }

    private static ChatResult answer(String text) {
        return new ChatResult("Fake answer to \"" + lastLine(text) + "\" [1]", "fake-chat", false);
    }

    private static ChatResult call(String name, Map<String, Object> arguments) {
        return new ChatResult("", "fake-chat", false, List.of(new ToolCall("fake-call", name, arguments, null)));
    }

    private static String lastLine(String text) {
        String[] lines = text.strip().split("\n");
        return lines[lines.length - 1];
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Map<String, Object> schema, String suffix) {
        Map<String, Object> value = new LinkedHashMap<>();
        ((Map<String, Map<String, Object>>) schema.get("properties"))
                .forEach((name, property) -> value.put(name, value(property, name + suffix)));
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Object value(Map<String, Object> schema, String name) {
        return switch ((String) schema.get("type")) {
            case "object" -> object(schema, " of " + name);
            case "array" -> IntStream.rangeClosed(1, Math.max(1, (int) schema.getOrDefault("minItems", 1)))
                    .mapToObj(i -> value((Map<String, Object>) schema.get("items"), name + " " + i)).toList();
            case "integer" -> schema.getOrDefault("minimum", 1);
            case "boolean" -> true;
            default -> name;
        };
    }
}
