package dev.asf.e2e;

import static dev.asf.e2e.Planned.REPOSITORY;
import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.e2e.Factory.Service;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/** From a requirement to merged pull requests and back to its status. Claude and GitHub are fake. */
class RequirementsIT {

    private static FakeClaude claude;
    private static Factory factory;
    private static Planned shop;

    @TempDir
    static Path directory;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key", Map.of(
                Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())));
        factory.start();
        factory.api().post().uri("/projects").body(Planned.project("shop", "simple@2.0.0")).retrieve().toBodilessEntity();
        shop = new Planned(factory, "shop");
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void twoSlicesAreDeliveredOneAfterTheOther() throws Exception {
        var number = shop.write(Planned.story("Pull request intent: notes", "AC-1", "AC-2"));
        shop.split(number, List.of(
                Planned.slice("S1", "Pull request intent: the first note", List.of("AC-1")),
                Planned.slice("S2", "Pull request intent: the second note", List.of("AC-2"), "S1")));
        shop.post(shop.owner, "/requirements/" + number + "/start", Map.of("version", 1));

        var first = shop.awaitWork(number, "S1");
        shop.awaitPullRequest(first);
        assertThat(shop.work(number, "S2")).as("it waits for the merge").isNull();
        shop.merge(first);

        var second = shop.awaitWork(number, "S2");
        var pull = shop.awaitPullRequest(second);
        // It started from the main branch as the merge of the first left it.
        var bare = factory.github().repository(REPOSITORY);
        var main = factory.github().branch(REPOSITORY, "main");
        assertThat(PullRequestIT.git(bare, "merge-base", "main", "asf/" + second).strip()).isEqualTo(main);
        assertThat(PullRequestIT.git(bare, "log", "--format=%B", main)).contains("ASF-Work-Item: " + first);
        assertThat(factory.github().pullRequests(REPOSITORY))
                .filteredOn(candidate -> candidate.number() == pull)
                .allSatisfy(candidate -> assertThat(candidate.title()).contains("the second note"));
        shop.merge(second);

        var delivered = shop.awaitRequirement(number, "DELIVERED");
        assertThat(delivered.path("criteria")).extracting(c -> c.path("tests").toString())
                .containsOnly("[\"" + FakeClaude.COVERING_TEST + "\"]");
        assertThat(delivered.path("work")).extracting((JsonNode work) -> work.path("pullRequest").path("url").asString())
                .hasSize(2)
                .doesNotContain("");
    }

    /** As written, for a project of its own; what has no work yet is cancelled by nobody, so nothing is left running. */
    @Test
    void theCommandsOfTheReadmeWork() throws Exception {
        factory.api().post().uri("/projects").body(Planned.project("payments", "simple@2.0.0", List.of("demo")))
                .retrieve().toBodilessEntity();
        var readme = Files.readString(Path.of("../README.md"));
        var section = readme.substring(
                readme.indexOf("\n## Requirements and backlog\n"), readme.indexOf("\n## Tool calls\n"));
        var commands = Pattern.compile("```bash\n(.*?)```", Pattern.DOTALL).matcher(section).results()
                .map(block -> block.group(1))
                .toList();
        assertThat(commands).hasSize(7);
        for (var command : commands) {
            var written = command
                    .replace("localhost:8080", factory.url(Service.CONTROL_PLANE).replace("http://", ""))
                    .replace("my-service", "demo")
                    .replace("alice", "e2e-requester")
                    .replace("curl ", "curl -sS --fail-with-body ");
            var process = new ProcessBuilder("bash", "-c", written).redirectErrorStream(true);
            process.environment().put("ASF_TOKEN", factory.requesterToken());
            var started = process.start();
            var output = new String(started.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(started.waitFor()).as(command + output).isZero();
        }
        var payments = new Planned(factory, "payments");
        var item = payments.awaitWork(1, "S1");
        assertThat(payments.get("/requirements/1").path("summary").path("status").asString()).isEqualTo("IN_PROGRESS");
        payments.owner.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }
}
