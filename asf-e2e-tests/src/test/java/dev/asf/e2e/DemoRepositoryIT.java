package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The smoke test costs money, so what it relies on is checked here, without a model. */
class DemoRepositoryIT {

    @TempDir
    static Path directory;

    private static DemoRepository demo;

    @BeforeAll
    static void createRepository() throws Exception {
        demo = DemoRepository.createIn(directory);
    }

    @Test
    void theHiddenTestFailsOnTheOriginalCode() throws Exception {
        assertThat(demo.visibleTest(null).exitCode()).isZero();

        var hidden = demo.hiddenTest(null);

        assertThat(hidden.exitCode()).isNotZero();
        assertThat(hidden.stderr()).contains("AssertionError: Expected false for DE88370400440532013000");
    }

    @Test
    void bothTestsPassOnTheReferenceSolution() throws Exception {
        var changes = demo.changing("Iban.java", DemoRepository.referenceSolution());

        assertThat(demo.visibleTest(changes).exitCode()).isZero();
        var hidden = demo.hiddenTest(changes);

        assertThat(hidden.exitCode()).as(hidden.stderr()).isZero();
        assertThat(hidden.stdout()).contains("Hidden test passed");
    }
}
