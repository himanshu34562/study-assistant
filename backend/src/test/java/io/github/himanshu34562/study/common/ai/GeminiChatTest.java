package io.github.himanshu34562.study.common.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.himanshu34562.study.common.ai.ChatProvider.ChatResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.Message;
import io.github.himanshu34562.study.common.ai.ChatProvider.Role;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolCall;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolResult;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolSpec;
import io.github.himanshu34562.study.common.ai.ChatProvider.ToolUse;
import tools.jackson.databind.JsonNode;

/** What we send to a chat model and how we read its answers. The answers copy real ones (Jan 1, 2027). */
class GeminiChatTest {

    private static final List<Message> QUESTION = List.of(new Message(Role.USER, "hi"));

    private final List<Duration> slept = new ArrayList<>();
    private GeminiServer server;
    private ChatProvider chat;

    @BeforeEach
    void startServer() throws IOException {
        server = new GeminiServer();
        Retrier retrier = new Retrier(new RetrySettings(2, Duration.ofSeconds(1), Duration.ofSeconds(3)), slept::add);
        chat = new FallbackChat(new GeminiChat(server.client(), "main", 100, retrier),
                new GeminiChat(server.client(), "spare", 100, retrier));
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void sendsInstructionsAndHistoryInGeminisShape() {
        server.answer(200, reply("TCP [1].", "STOP"));

        ChatResult result = chat.chat(List.of(new Message(Role.SYSTEM, "be brief"), new Message(Role.USER, "q1"),
                new Message(Role.ASSISTANT, "a1"), new Message(Role.USER, "q2")));

        assertThat(result).isEqualTo(new ChatResult("TCP [1].", "main", false));
        assertThat(server.keysAndPaths).containsExactly("test-key /v1beta/models/main:generateContent");
        JsonNode sent = server.requests.getFirst();
        assertThat(sent.at("/systemInstruction/parts/0/text").asString()).isEqualTo("be brief");
        assertThat(sent.get("systemInstruction").has("role")).isFalse();
        assertThat(sent.get("contents")).extracting(c -> c.get("role").asString() + ":" + c.at("/parts/0/text").asString())
                .containsExactly("user:q1", "model:a1", "user:q2");
        assertThat(sent.at("/generationConfig/maxOutputTokens").asInt()).isEqualTo(100);
    }

    @Test
    void reasoningIsLeftOutAndACutOffAnswerIsMarked() {
        server.answer(200, """
                {"candidates": [{"content": {"parts": [{"text": "hmm", "thought": true},
                  {"text": "Half an ans", "thoughtSignature": "x"}]}, "finishReason": "MAX_TOKENS"}]}""");

        assertThat(chat.chat(QUESTION)).isEqualTo(new ChatResult("Half an ans", "main", true));
    }

    @Test
    void aBusyModelGetsOneRetryThenTheSpareAnswers() {
        server.answer(503, "{}");
        server.answer(503, "{}");
        server.answer(200, reply("ok", "STOP"));

        assertThat(chat.chat(QUESTION).model()).isEqualTo("spare");
        assertThat(slept).hasSize(1);
    }

    @Test
    void aLongWaitOrUsedUpQuotaGoesStraightToTheSpare() {
        server.answer(429, "{\"error\": {\"details\": [{\"retryDelay\": \"40s\"}]}}");
        server.answer(200, reply("ok", "STOP"));
        server.answer(429, "{\"error\": {\"details\": [{\"quotaId\": \"RequestsPerDayPerModel\"}]}}");
        server.answer(200, reply("ok", "STOP"));

        assertThat(chat.chat(QUESTION).model()).isEqualTo("spare");
        assertThat(chat.chat(QUESTION).model()).isEqualTo("spare");
        assertThat(slept).isEmpty();
    }

    @Test
    void blockedOrEmptyAnswersAreErrors() {
        server.answer(200, "{\"promptFeedback\": {\"blockReason\": \"SAFETY\"}}");
        server.answer(200, "{\"candidates\": [{\"finishReason\": \"SAFETY\"}]}");

        assertThatThrownBy(() -> chat.chat(QUESTION)).isInstanceOf(AiException.class)
                .hasMessage("spare gave an empty answer (SAFETY)");
    }

    private static String reply(String text, String finishReason) {
        return "{\"candidates\": [{\"content\": {\"role\": \"model\", \"parts\": [{\"text\": \"" + text
                + "\"}]}, \"finishReason\": \"" + finishReason + "\"}], "
                + "\"usageMetadata\": {\"promptTokenCount\": 5, \"candidatesTokenCount\": 2, \"totalTokenCount\": 7}}";
    }

    private static final ToolSpec ADD = new ToolSpec("add", "Adds a topic",
            Map.of("type", "object", "properties", Map.of("topic", Map.of("type", "string"))));

    @Test
    void toolsAreDeclaredAndToolCallsAreRead() {
        server.answer(200, """
                {"candidates": [{"content": {"role": "model", "parts": [
                  {"functionCall": {"name": "add", "args": {"topic": "TCP"}, "id": "call_1"}, "thoughtSignature": "sig"},
                  {"functionCall": {"name": "add", "args": {"topic": "UDP"}, "id": "call_2"}}]}, "finishReason": "STOP"}]}""");

        ChatResult result = chat.chat(QUESTION, List.of(ADD), ToolUse.AUTO);

        assertThat(result.text()).isEmpty();
        assertThat(result.toolCalls()).containsExactly(new ToolCall("call_1", "add", Map.of("topic", "TCP"), "sig"),
                new ToolCall("call_2", "add", Map.of("topic", "UDP"), null));
        JsonNode sent = server.requests.getFirst();
        assertThat(sent.at("/tools/0/functionDeclarations/0/name").asString()).isEqualTo("add");
        assertThat(sent.at("/tools/0/functionDeclarations/0/parameters/properties/topic/type").asString()).isEqualTo("string");
        assertThat(sent.at("/toolConfig/functionCallingConfig/mode").asString()).isEqualTo("AUTO");
    }

    // Gemini answers 400 when a signature is missing, so it has to go back exactly as it came.
    @Test
    void callsGoBackWithTheirSignatureAndAllResultsInOneTurn() {
        server.answer(200, reply("Added.", "STOP"));
        ToolCall first = new ToolCall("call_1", "add", Map.of("topic", "TCP"), "sig");
        ToolCall second = new ToolCall("call_2", "add", Map.of("topic", "UDP"), null);

        chat.chat(List.of(QUESTION.getFirst(), Message.toolCalls(List.of(first, second)), Message.toolResults(
                List.of(new ToolResult(first, "ok"), new ToolResult(second, "full")))), List.of(ADD), ToolUse.NONE);

        JsonNode sent = server.requests.getFirst();
        assertThat(sent.get("contents")).extracting(c -> c.get("role").asString()).containsExactly("user", "model", "user");
        assertThat(sent.at("/contents/1/parts/0/thoughtSignature").asString()).isEqualTo("sig");
        assertThat(sent.at("/contents/1/parts/1").has("thoughtSignature")).isFalse();
        assertThat(sent.at("/contents/2/parts/1/functionResponse/id").asString()).isEqualTo("call_2");
        assertThat(sent.at("/contents/2/parts/1/functionResponse/response/result").asString()).isEqualTo("full");
        assertThat(sent.at("/toolConfig/functionCallingConfig/mode").asString()).isEqualTo("NONE");
    }

    @Test
    void anAnswerThatBreaksOffIsTriedAgainButNonsenseIsNot() {
        server.answer(GeminiServer.BROKEN, "{\"candidates\": [");
        server.answer(200, reply("ok", "STOP"));
        assertThat(chat.chat(QUESTION).model()).isEqualTo("main");
        assertThat(slept).hasSize(1);

        server.answer(200, "not json");
        server.answer(200, reply("ok", "STOP"));
        assertThat(chat.chat(QUESTION).model()).isEqualTo("spare");
        assertThat(slept).hasSize(1);
    }
}
