package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Exit;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.quality.core.domain.model.CoverageRule;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class CoverageSettingsTest {

    private static final String PREFIX = "asf.sandbox.repositories.";

    private final MockEnvironment environment = new MockEnvironment()
            .withProperty(PREFIX + "measured.url", "/r/measured")
            .withProperty(PREFIX + "measured.coverage.command[0]", "mvn")
            .withProperty(PREFIX + "measured.coverage.command[1]", "verify")
            .withProperty(PREFIX + "measured.coverage.report", "target/site/jacoco/jacoco.xml")
            .withProperty(PREFIX + "measured.coverage.format", "jacoco")
            .withProperty(PREFIX + "bare.url", "/r/bare");

    @Test
    void readsTheCoverageOfARepository() {
        var settings = CoverageSettings.read(environment);

        assertThat(settings.of("measured")).contains(new CoverageRule(
                List.of("mvn", "verify"), "target/site/jacoco/jacoco.xml", CoverageRule.Format.JACOCO));
        assertThat(settings.of("bare")).isEmpty();
    }

    @Test
    void stopsOnAWrongSettingAndNamesIt() {
        environment.setProperty(PREFIX + "measured.coverage.format", "cobertura");

        assertThatThrownBy(() -> CoverageSettings.read(environment))
                .hasMessageContaining("measured")
                .hasMessageContaining("jacoco or lcov");
    }

    @Test
    void doesNotStartWhenTheNewWorkAsksForCoverageThatARepositoryCannotMeasure() {
        var settings = CoverageSettings.read(environment);

        assertThatThrownBy(() -> settings.requireMeasurable(workflow(80), ALL))
                .hasMessageContaining("[bare]")
                .hasMessageContaining("test");
        settings.requireMeasurable(workflow(null), ALL);
        // That of a project without the repository.
        settings.requireMeasurable(workflow(80), List.of("measured"));
    }

    @Test
    void doesNotStartWhenTheNewWorkAsksForAGainThatARepositoryCannotMeasure() {
        var settings = CoverageSettings.read(environment);
        var gain = new CompiledWorkflow("simple", "1.2.0", List.of(
                new Stage("implement", "coder"),
                new Stage("test", "tester", new Rework("implement", 3), null,
                        new Exit(Set.of(QualityCheck.COVERAGE_GAIN), Severity.HIGH, null))));

        assertThatThrownBy(() -> settings.requireMeasurable(gain, ALL))
                .hasMessageContaining("a gain in coverage")
                .hasMessageContaining("[bare]");
    }

    private static final List<String> ALL = List.of("measured", "bare");

    private static CompiledWorkflow workflow(Integer coverage) {
        return new CompiledWorkflow("simple", "1.2.0", List.of(
                new Stage("implement", "coder"),
                new Stage("test", "tester", new Rework("implement", 3), null,
                        new Exit(Set.of(QualityCheck.TESTS), Severity.HIGH, coverage))));
    }
}
