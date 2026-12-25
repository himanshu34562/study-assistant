package io.github.himanshu34562.study;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import io.github.himanshu34562.study.common.HealthController;

/**
 * Full-context test: @SpringBootTest starts the whole application context, as main() would
 * (without opening a real port). Fails if any bean cannot be created, and checks that component
 * scanning reaches the modules, which catches StudyApplication being moved into a sub-package.
 */
@SpringBootTest
class StudyApplicationTest {

    // The application context is Spring's container holding every bean.
    @Autowired
    private ApplicationContext context;

    @Test
    void contextStartsAndFindsTheHealthController() {
        assertThat(context.getBean(HealthController.class)).isNotNull();
    }
}
