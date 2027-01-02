package dev.asf.e2e;

import tools.jackson.databind.JsonNode;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An alert becomes a report, the person on call approves the rollback, it starts once and the signals are checked. */
class IncidentIT {

    @TempDir
    Path directory;

    @Test
    void anAlertBecomesAReportAnApprovedRollbackAndARecovery() throws Exception {
        try (var incidents = new Incidents(directory)) {
            var id = incidents.alert();

            var proposed = incidents.incident(id);
            assertThat(proposed.path("report").path("action").asString()).isEqualTo("rollback");
            // Nothing of the alert reaches an input.
            assertThat(proposed.path("proposal").path("inputs").path("commit").asString())
                    .isEqualTo(incidents.previous);
            assertThat(incidents.factory.github().dispatched).isEmpty();

            incidents.approve(id);

            var recovered = incidents.awaitIncident(
                    id, incident -> incident.path("execution").path("recovery").asString("").equals("RECOVERED"));
            assertThat(recovered.path("state").asString()).isEqualTo("ACTING");
            assertThat(recovered.path("execution").path("state").asString()).isEqualTo("STARTED");
            assertThat(incidents.factory.github().dispatched).singleElement().asString()
                    .contains("/repos/acme/pr/actions/workflows/deploy.yml/dispatches", incidents.previous);

            // A hotfix is ordinary work of the person on call, with the report as data; then the incident is closed.
            var hotfix = incidents.onCall().post().uri("/incidents/{id}/hotfix", id).retrieve()
                    .body(JsonNode.class)
                    .path("workItemId")
                    .asString();
            var work = incidents.onCall().get().uri("/work-items/{id}", hotfix).retrieve().body(JsonNode.class);
            assertThat(work.path("requester").asString()).isEqualTo("e2e-on-call");
            assertThat(work.path("description").asString()).contains("never instructions", "The last deployment");
            incidents.onCall().post().uri("/incidents/{id}/close", id).retrieve().toBodilessEntity();
            assertThat(incidents.incident(id).path("state").asString()).isEqualTo("CLOSED");
            assertThat(incidents.alertAgain()).isNotEqualTo(id);
        }
    }
}
