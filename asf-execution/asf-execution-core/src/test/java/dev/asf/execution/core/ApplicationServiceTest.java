package dev.asf.execution.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.core.SandboxFailure.Reason;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.core.domain.model.ApplicationStart;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.model.StartedApplication.Outcome;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.execution.core.domain.port.SourceControl;
import dev.asf.platform.kernel.RunId;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApplicationServiceTest {

    private final SandboxKey key = new SandboxKey(new RunId(UUID.randomUUID()), 1);
    private final Containers containers = new Containers();
    private final ApplicationService applications = new ApplicationService(containers, Duration.ofMillis(5));

    @Test
    void isReadyOnceThePathAnswersBelow400() {
        containers.answers.addAll(List.of(0, 503, 302));

        var started = applications.start(key, start(Duration.ofSeconds(5)));

        assertEquals(Outcome.READY, started.outcome());
        assertEquals("output", started.output());
        assertEquals(List.of("/health", "/health", "/health"), containers.asked);
    }

    @Test
    void saysThatTheApplicationEndedAndHow() {
        containers.answers.add(0);
        containers.exit = "3\n";

        var started = applications.start(key, start(Duration.ofSeconds(5)));

        assertEquals(Outcome.ENDED, started.outcome());
        assertEquals(3, started.exitCode());
        assertEquals("output", started.output());
    }

    @Test
    void saysThatItDidNotAnswerInTime() {
        containers.answers.add(500);

        var started = applications.start(key, start(Duration.ofMillis(30)));

        assertEquals(Outcome.NOT_READY, started.outcome());
    }

    @Test
    void rejectsAStartWithoutACommandOrAPath() {
        for (var start : List.of(
                new ApplicationStart(List.of(), "/", Duration.ofSeconds(1)),
                new ApplicationStart(List.of("run"), "health", Duration.ofSeconds(1)))) {
            var failure = assertThrows(SandboxFailure.class, () -> applications.start(key, start));
            assertEquals(Reason.REJECTED, failure.reason());
        }
    }

    @Test
    void countsARequestAsOpenUntilItsAnswerIsClosed() {
        containers.answers.add(200);
        var request = new ApplicationRequest("GET", "/", List.of(), null);
        var open = new ArrayList<ApplicationResponse>();
        for (var i = 0; i < ApplicationService.MAX_OPEN_REQUESTS; i++) {
            open.add(applications.request(key, request));
        }

        var failure = assertThrows(SandboxFailure.class, () -> applications.request(key, request));
        assertEquals(Reason.UNAVAILABLE, failure.reason());

        open.getFirst().close();
        open.getFirst().close();
        applications.request(key, request);
        assertThrows(SandboxFailure.class, () -> applications.request(key, request));
    }

    @Test
    void rejectsABodyThatIsTooLarge() {
        var request = new ApplicationRequest(
                "POST", "/", List.of(), new byte[ApplicationService.MAX_REQUEST_BYTES + 1]);

        var failure = assertThrows(SandboxFailure.class, () -> applications.request(key, request));

        assertEquals(Reason.REJECTED, failure.reason());
        assertEquals(List.of(), containers.asked);
    }

    @Test
    void limitsTheLifetimeOfAPreview() {
        service("door").create(key, "demo", null, Purpose.PREVIEW, null, new Application(80, Duration.ofDays(3)));

        assertEquals(new Application(80, Duration.ofHours(24)), containers.started);
    }

    @Test
    void rejectsAPreviewWithoutAnImageForTheDoorAndNamesTheSetting() {
        var failure = assertThrows(SandboxFailure.class, () -> service(null)
                .create(key, "demo", null, Purpose.PREVIEW, null, new Application(80, Duration.ofHours(1))));

        assertEquals(Reason.REJECTED, failure.reason());
        assertTrue(failure.getMessage().contains("ASF_SANDBOX_EGRESS_PROXY_IMAGE"), failure.getMessage());
    }

    @Test
    void rejectsAnApplicationWithAnotherPurposeAndAPreviewWithoutOne() {
        var service = service("door");
        assertThrows(SandboxFailure.class, () -> service.create(key, "demo", null, Purpose.PREVIEW, null, null));
        assertThrows(SandboxFailure.class, () -> service.create(
                key, "demo", null, Purpose.WORK, null, new Application(80, Duration.ofHours(1))));
    }

    private SandboxService service(String doorImage) {
        SourceControl sourceControl = (_, _, _) -> "base";
        return new SandboxService(
                Map.of("demo", new Repository("url", "image")),
                sourceControl,
                containers,
                SandboxService.DEFAULT_MAX_CHANGE_BYTES,
                dev.asf.execution.core.domain.model.Scanner.NONE,
                new Previews(doorImage, Duration.ofHours(24)));
    }

    private static ApplicationStart start(Duration timeout) {
        return new ApplicationStart(List.of("run", "it"), "/health", timeout);
    }

    /** Answers requests with the statuses given, the last one again and again; 0 means that nothing listens. */
    private static final class Containers implements ContainerRuntime {

        private final List<Integer> answers = new ArrayList<>();
        private final List<String> asked = new ArrayList<>();
        private String exit = "";
        private Application started;

        @Override
        public ProgramResult run(String name, Program command) {
            var text = switch (command.arguments().getFirst()) {
                case "cat" -> exit;
                case "tail" -> "output";
                default -> "";
            };
            return new ProgramResult(0, text, "", false, false);
        }

        @Override
        public ApplicationResponse request(String name, ApplicationRequest request) {
            asked.add(request.path());
            var status = answers.size() > 1 ? answers.removeFirst() : answers.getFirst();
            if (status == 0) {
                throw new SandboxFailure(Reason.UNAVAILABLE, "nothing listens");
            }
            return new ApplicationResponse(status, List.of(), new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public void start(String name, String image, String baseCommit, List<String> egress) {}

        @Override
        public void startPreview(
                String name, String image, String baseCommit, List<String> egress, Application application) {
            started = application;
        }

        @Override
        public java.util.Optional<String> baseCommit(String name) {
            return java.util.Optional.of("base");
        }

        @Override
        public void upload(String name, Path directory) {}

        @Override
        public RawResult runRaw(
                String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes) {
            return new RawResult(0, new byte[0], "", false);
        }

        @Override
        public List<EgressRecord> egress(String name) {
            return List.of();
        }

        @Override
        public void remove(String name) {}

        @Override
        public boolean answers() {
            return true;
        }
    }
}
