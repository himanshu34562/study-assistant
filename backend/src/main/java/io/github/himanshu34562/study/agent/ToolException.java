package io.github.himanshu34562.study.agent;

/** A tool couldn't do what was asked. The message goes to the model, so that it can try another way. */
class ToolException extends RuntimeException {
    ToolException(String message) {
        super(message);
    }
}
