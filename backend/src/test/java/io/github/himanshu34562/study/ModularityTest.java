package io.github.himanshu34562.study;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Guards the modular monolith. Each direct subpackage of the root package (auth, common,
 * documents, warmup...) is one module. verify() fails the build if a module reaches into
 * another's subpackages (internals), or if modules depend on each other in a cycle.
 *
 * <p>No Spring context and no database: it only reads compiled classes (with ArchUnit),
 * so it takes well under a second.
 */
class ModularityTest {

    // Built once: scanning the classes is the slow part.
    static final ApplicationModules modules = ApplicationModules.of(StudyApplication.class);

    @Test
    void modulesOnlyUseEachOthersPublicApi() {
        modules.verify();
    }

    @Test
    void printModulesForTheRecord() {
        // Lists each module, its public types and its dependencies in the test log.
        // Useful when reading the build output; asserts nothing.
        modules.forEach(System.out::println);
    }
}
