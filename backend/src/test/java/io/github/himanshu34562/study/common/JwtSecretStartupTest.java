package io.github.himanshu34562.study.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.PrintWriter;
import java.io.StringWriter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Starts a tiny real application (JwtConfig only: no web server, no database) with a bad secret and
 * reads everything it printed: startup must fail with a useful message that never shows the secret.
 */
@ExtendWith(OutputCaptureExtension.class)  // captures System.out and System.err, log lines included
class JwtSecretStartupTest {

    @Test
    void shortSecretStopsStartupWithoutPrintingIt(CapturedOutput output) {
        String secret = "leaky-short-secret";

        Throwable failure = start("--app.jwt.secret=" + secret);

        assertThat(failure).isNotNull();
        assertThat(output).contains("APPLICATION FAILED TO START", "must be at least 32 characters");
        assertThat(output).doesNotContain(secret);
        assertThat(stackTrace(failure)).doesNotContain(secret);  // also safe if someone logs the exception
    }

    @Test
    void missingSecretSaysWhichVariableToSet(CapturedOutput output) {
        assertThat(start("--app.jwt.secret=")).isNotNull();

        assertThat(output).contains("put JWT_SECRET in the environment");
    }

    // Command-line arguments win over application.yml and the environment.
    private static Throwable start(String argument) {
        return catchThrowable(() -> new SpringApplicationBuilder(JwtConfig.class)
                .web(WebApplicationType.NONE)
                .run(argument)
                .close());
    }

    private static String stackTrace(Throwable failure) {
        StringWriter text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
