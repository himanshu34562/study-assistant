package io.github.himanshu34562.study.agent;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.github.himanshu34562.study.common.ai.AiException;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolCall;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolSpec;
import jakarta.validation.Validator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the model's tool calls. Never throws: whatever goes wrong becomes text for the model, which
 * can then correct itself or tell the user.
 */
@Component
class ToolBox {

    private static final Logger log = LoggerFactory.getLogger(ToolBox.class);

    private final Map<String, AgentTool<?>> tools;
    private final JsonMapper json;
    private final Validator validator;

    ToolBox(List<AgentTool<?>> tools, JsonMapper json, Validator validator) {
        this.tools = tools.stream().collect(Collectors.toUnmodifiableMap(AgentTool::name, tool -> tool));
        this.json = json;
        this.validator = validator;
    }

    List<ToolSpec> specs() {
        return tools.values().stream().map(t -> new ToolSpec(t.name(), t.description(), t.parameters())).toList();
    }

    String run(AgentRun run, ToolCall call) {
        AgentTool<?> tool = tools.get(call.name());
        if (tool == null) {
            return "Error: there is no tool called " + call.name() + ".";
        }
        try {
            return run(tool, run, call.arguments());
        } catch (ToolException e) {
            return "Error: " + e.getMessage();
        } catch (AiException e) {
            log.warn("Tool {}: {}", call.name(), e.getMessage());
            return "Error: the AI service is busy, so this did not work. Tell the student to try again later.";
        } catch (RuntimeException e) {
            log.error("Tool {} failed", call.name(), e);
            return "Error: this did not work because of a technical problem.";
        }
    }

    private <A> String run(AgentTool<A> tool, AgentRun run, Map<String, Object> arguments) {
        A checked;
        try {
            checked = json.convertValue(arguments, tool.arguments());
        } catch (JacksonException e) {
            throw new ToolException("the arguments do not fit the schema.");
        }
        String problems = validator.validate(checked).stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage()).sorted().collect(Collectors.joining("; "));
        if (!problems.isEmpty()) {
            throw new ToolException(problems + ".");
        }
        return tool.run(run, checked);
    }
}
