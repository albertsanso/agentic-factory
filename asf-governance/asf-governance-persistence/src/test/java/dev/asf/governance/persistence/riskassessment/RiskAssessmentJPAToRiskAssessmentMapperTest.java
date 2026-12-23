package dev.asf.governance.persistence.riskassessment;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.governance.core.domain.model.AssessedFile;
import dev.asf.governance.core.domain.model.Risk;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.model.RiskReason;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.RiskTier;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** Rows of every release give the same assessment, read with the JSON mapper that the application has. */
class RiskAssessmentJPAToRiskAssessmentMapperTest {

    private static final String REASONS = """
            {"tier":{"level":2},"reasons":[{"rule":"default","tier":{"level":2},"files":["App.java"],"detail":null}],""";

    /** From the first release with risk tiers. */
    private static final String WITH_COUNTS = REASONS + """
            "files":[{"path":"App.java","deleted":false,"binary":false,"ordinary":true,"addedLines":2,"removedLines":1},\
            {"path":"gone.png","deleted":true,"binary":true,"ordinary":true,"addedLines":0,"removedLines":0}]}""";

    /** From the releases with review agents, which stored the lines of the change. */
    private static final String WITH_LINES = REASONS + """
            "files":[{"path":"App.java","deleted":false,"created":false,"binary":false,"ordinary":true,\
            "added":[{"number":1,"text":"int secret;"},{"number":2,"text":"a\\u0000b"}],\
            "removed":[{"number":1,"text":"int x;"}]},\
            {"path":"gone.png","deleted":true,"created":false,"binary":true,"ordinary":true,"added":[],"removed":[]}]}""";

    private static final Risk RISK = new Risk(
            new RiskTier(2),
            List.of(new RiskReason(RiskReason.DEFAULT, new RiskTier(2), List.of("App.java"), null)),
            List.of(
                    new AssessedFile("App.java", false, false, true, 2, 1),
                    new AssessedFile("gone.png", true, true, true, 0, 0)));

    @Test
    void rowsOfEveryShapeGiveTheSameAssessment() {
        withJson(json -> {
            assertThat(read(json, WITH_COUNTS, null, null).risk()).isEqualTo(RISK);
            assertThat(read(json, WITH_LINES, null, null).risk()).isEqualTo(RISK);
            assertThat(read(json, json.writeValueAsString(RISK), null, null).risk()).isEqualTo(RISK);
        });
    }

    @Test
    void aNewRowHoldsNoLineOfTheChange() {
        withJson(json -> {
            var file = AssessedFile.of(new ChangedFile(
                    "App.java",
                    false,
                    true,
                    false,
                    true,
                    List.of(new ChangedFile.Line(1, "int secret;")),
                    List.of(new ChangedFile.Line(1, "int x;"))));

            assertThat(json.writeValueAsString(new Risk(new RiskTier(2), List.of(), List.of(file))))
                    .contains("\"addedLines\":1", "\"removedLines\":1")
                    .doesNotContain("secret", "int x");
        });
    }

    @Test
    void readsThePolicyVersionAndItsRolesAndNoneFromBeforeThem() {
        withJson(json -> {
            var before = read(json, WITH_COUNTS, null, null);
            assertThat(before.policyVersion()).isNull();
            assertThat(before.requiredRoles()).isEmpty();

            var nobody = read(json, WITH_COUNTS, "1.10.0", "");
            assertThat(nobody.policyVersion()).hasToString("1.10.0");
            assertThat(nobody.requiredRoles()).isEmpty();

            assertThat(read(json, WITH_COUNTS, "1.10.0", "code-owner,security").requiredRoles())
                    .containsExactly("code-owner", "security");
        });
    }

    private static RiskAssessment read(JsonMapper json, String risk, String policyVersion, String requiredRoles) {
        var row = new RiskAssessmentJPA();
        row.runId = new UUID(0, 1);
        row.workItemId = new UUID(0, 2);
        row.assessedAt = Instant.parse("2026-12-23T10:00:00Z");
        row.risk = risk;
        row.policyVersion = policyVersion;
        row.requiredRoles = requiredRoles;
        return new RiskAssessmentJPAToRiskAssessmentMapper(json).apply(row);
    }

    private static void withJson(Consumer<JsonMapper> test) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .run(context -> test.accept(context.getBean(JsonMapper.class)));
    }
}
