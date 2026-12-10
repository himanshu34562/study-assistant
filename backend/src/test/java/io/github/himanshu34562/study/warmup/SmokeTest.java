// Must match the folder path src/test/java/io/github/himanshu34562/study/warmup.
// Tests live in the SAME package as the code they test, so later they can reach
// package-private classes and methods (Java has no 'friend', so this is the usual way).
package io.github.himanshu34562.study.warmup;

// 'import static' brings in a static method by name, so we write assertTrue(...)
// instead of Assertions.assertTrue(...). Similar to 'using' in C++.
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Smoke test: the smallest possible check that the build works end to end.
 * It shows that Maven compiles test code, surefire finds and runs JUnit, and the
 * JVM is new enough. If this fails, the problem is the setup, not our code.
 * Surefire picks this class up automatically because its name ends in "Test".
 */
class SmokeTest{ // package-private (no 'public'): JUnit 5/6 doesn't need public test classes

    @Test // annotation: JUnit finds methods marked @Test (by reflection) and runs each one
    void runsOnJava21OrNewer(){
        // Major version of the JVM running the tests (21 for Temurin 21.0.13.1).
        // This checks the RUNTIME; the pom's maven.compiler.release=21 is what pins
        // the COMPILE target and API.
        int major=Runtime.version().feature();
        // '>= 21', not '== 21': a newer JVM can still run Java 21 bytecode.
        // The message is only built and shown if the assertion fails.
        assertTrue(major>=21, "expected Java 21+, got " +major);
    }
}
