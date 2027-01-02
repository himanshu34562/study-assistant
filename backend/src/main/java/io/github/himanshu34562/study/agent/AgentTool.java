package io.github.himanshu34562.study.agent;

import java.util.Map;

/**
 * Something the model can ask us to do. Every Spring bean of this type is offered to it. A is the
 * record its arguments are turned into and checked against; the model's JSON is as untrusted as a
 * user's.
 */
interface AgentTool<A> {

    String name();

    /** For the model: what it does and when to use it. */
    String description();

    /** JSON Schema of the arguments, for the model. */
    Map<String, Object> parameters();

    Class<A> arguments();

    /** Does the work and returns what the model should know. ToolException = tell the model what was wrong. */
    String run(AgentRun run, A arguments);
}
