package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.PolicyExamples;
import dev.asf.projectworkflow.rest.ProjectController.ProjectRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** The examples of the README about checks, read by the readers of the control plane. */
class ReadmeChecksTest {

    @TempDir
    Path directory;

    @Test
    void theExampleWorkflowIsTheShippedOne() throws IOException {
        Files.writeString(directory.resolve("simple-2.0.0.yaml"), example("\n## Change the workflow\n", "workflow:"));
        var shipped = Files.createDirectories(directory.resolve("shipped"));
        Files.copy(Path.of("../config/workflows/simple-2.0.0.yaml"), shipped.resolve("simple-2.0.0.yaml"));

        assertThat(WorkflowFiles.read(directory)).isEqualTo(WorkflowFiles.read(shipped));
    }

    @Test
    void theExampleRulesAreTheShippedOnes() throws IOException {
        var file = Files.writeString(
                directory.resolve("quality.yaml"),
                example("\n## Checks of a change\n", "max-vulnerability-data-age:"));

        var example = QualityFile.read(file);
        var shipped = QualityFile.read(Path.of("../config/quality.yaml"));

        assertThat(example.dependencies()).isEqualTo(shipped.dependencies());
        assertThat(example.maxVulnerabilityDataAge()).isEqualTo(shipped.maxVulnerabilityDataAge());
        assertThat(example.testCode()).isEqualTo(shipped.testCode());
        // Patterns have no equality of their own.
        assertThat(example.tests().toString()).isEqualTo(shipped.tests().toString());
    }

    @Test
    void theExampleOfCoverageIsRead() throws IOException {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ByteArrayResource(example("\n## Add a repository\n", "coverage:")
                .getBytes(StandardCharsets.UTF_8)));
        var environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("readme", yaml.getObject()));

        assertThat(CoverageSettings.read(environment).of("my-service")).isPresent();
    }

    @Test
    void theExampleOfAnApplicationIsRead() throws IOException {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ByteArrayResource(example("\n## Add a repository\n", "preview:")
                .getBytes(StandardCharsets.UTF_8)));
        var environment = new MockEnvironment();
        environment.getPropertySources().addFirst(new PropertiesPropertySource("readme", yaml.getObject()));

        var settings = PreviewSettings.read(environment);

        assertThat(settings.application("my-service")).isPresent();
        assertThat(settings.of("my-service")).isPresent();
    }

    @Test
    void theExampleOfAWorkflowWithEndToEndTestsIsAccepted() throws IOException {
        Files.writeString(directory.resolve("simple-2.1.0.yaml"), example("\n## Checks of a change\n", "workflow:"));

        var workflows = WorkflowFiles.read(directory);

        assertThat(workflows).hasSize(1);
        assertThat(workflows.toString()).contains("end-to-end");
    }

    /** Only an excerpt of the rules, so it lacks mandatory ones; its examples come out as they say. */
    @Test
    void theExampleOfAPolicyIsReadAndPassesItsExamples() throws IOException {
        var version = Files.createDirectories(directory.resolve("policies/1.1.0"));
        Files.writeString(version.resolve("policy.yaml"), example("\n## Risk tiers\n", "default-tier:"));
        Files.writeString(version.resolve("tests.yaml"), example("\n## Risk tiers\n", "tests:"));

        var policy = PolicyFiles.read(version.getParent()).getFirst();

        assertThat(PolicyExamples.problem(new PathRulesEngine(), policy)).isEmpty();
        var shipped = PolicyFiles.read(Path.of("../config/policies")).getFirst();
        assertThat(policy.approvals()).isEqualTo(shipped.approvals());
        assertThat(shipped.rules().rules()).containsAll(policy.rules().rules());
    }

    @Test
    void theExampleOfRiskClassesHoldsTheShippedOnes() throws IOException {
        var version = Files.createDirectories(directory.resolve("policies/1.1.0"));
        Files.writeString(
                version.resolve("policy.yaml"),
                example("\n## Risk tiers\n", "default-tier:") + example("\n## Risk tiers\n", "risk-classes:"));
        Files.writeString(version.resolve("tests.yaml"), example("\n## Risk tiers\n", "tests:"));

        assertThat(PolicyFiles.read(version.getParent()).getFirst().classes())
                .isNotEmpty()
                .isEqualTo(PolicyFiles.read(Path.of("../config/policies")).getLast().classes());
    }

    @Test
    void theExampleOfARunbookIsRead() throws IOException {
        Files.createDirectories(directory.resolve("my-service"));
        Files.writeString(directory.resolve("my-service/1.0.0.yaml"), example("\n### Runbooks\n", "runbook:"));

        var runbooks = RunbookFiles.read(directory, repository -> java.util.Optional.of(
                org.mockito.Mockito.mock(dev.asf.changedelivery.core.DeliveryTarget.class)));

        assertThat(runbooks).singleElement().satisfies(runbook -> assertThat(runbook.actions()).hasSize(1));
    }

    /** The two requests about a project have the fields that the control plane reads, and no others. */
    @Test
    void theExamplesOfProjectsAreRead() throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var strict = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
        var requests = new ArrayList<ProjectRequest>();
        for (var at = readme.indexOf("<<'JSON'\n"); at >= 0; at = readme.indexOf("<<'JSON'\n", at + 1)) {
            var from = at + "<<'JSON'\n".length();
            requests.add(strict.readValue(readme.substring(from, readme.indexOf("\nJSON\n", from)), ProjectRequest.class));
        }

        assertThat(requests).hasSize(2);
        assertThat(requests.getFirst().key()).isEqualTo("payments");
        assertThat(requests.getLast().revision()).isEqualTo(1);
        for (var request : requests) {
            assertThat(request.workflow()).isEqualTo("simple@2.0.0");
            assertThat(request.approvers().values()).allMatch(users -> request.members().containsAll(users));
        }
    }

    /** RequirementsIT runs the commands of this section. */
    @Test
    void theExampleOfARequirementIsRead() throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var from = readme.indexOf("<<'REQUIREMENT'\n") + "<<'REQUIREMENT'\n".length();
        var request = JsonMapper.builder()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build()
                .readValue(
                        readme.substring(from, readme.indexOf("\nREQUIREMENT\n", from)),
                        dev.asf.workmanagement.rest.RequirementController.NewRequirementRequest.class);

        assertThat(request.level()).isEqualTo("story");
        assertThat(request.criteria()).extracting(criterion -> criterion.id()).containsExactly("AC-1", "AC-2");
    }

    /** The first YAML block after {@code heading} that holds {@code marker}. */
    private static String example(String heading, String marker) throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var from = readme.indexOf(heading);
        while (true) {
            var start = readme.indexOf("```yaml\n", from) + "```yaml\n".length();
            var block = readme.substring(start, readme.indexOf("```", start));
            if (block.contains(marker)) {
                return block;
            }
            from = start + block.length();
        }
    }
}
