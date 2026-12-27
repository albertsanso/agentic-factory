package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxMerge;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.application.createsandbox.CreateSandboxCommandHandler;
import dev.asf.execution.core.application.findconflicts.FindConflictsQueryHandler;
import dev.asf.execution.core.application.findsandboxchanges.FindSandboxChangesQueryHandler;
import dev.asf.execution.core.domain.model.EgressRecord;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.web.client.RestClient;

/** The client and the controller of the changes, over HTTP, with a container tool that is not there. */
class SandboxChangesOverHttpTest {

    /** Not UTF-8, with a zero byte: nothing on the way may decode it. */
    private static final byte[] BYTES = {'+', (byte) 0xE9, (byte) 0x85, 0, (byte) 0xFF, '\r', '\n'};

    private static final SandboxId ID = new SandboxId(new RunId(UUID.randomUUID()), 1);
    private static final Containers CONTAINERS = new Containers();

    @TempDir
    static Path directory;

    private static ConfigurableApplicationContext context;
    private static HttpSandboxClient toolGateway;
    private static HttpSandboxClient controlPlane;

    @BeforeAll
    static void start() {
        var identities = Identities.in(directory);
        var sandboxes = new SandboxService(
                Map.of("demo", new Repository("file:///demo", "image")),
                (url, commit, checkout) -> commit == null ? "head" : commit,
                CONTAINERS);
        CommandBus commands = new SynchronousCommandBus(List.of(new CreateSandboxCommandHandler(sandboxes)));
        QueryBus queries = new SynchronousQueryBus(List.of(
                new FindSandboxChangesQueryHandler(sandboxes), new FindConflictsQueryHandler(sandboxes)));
        context = new SpringApplicationBuilder(ExecutionApplication.class)
                .initializers(application -> {
                    var beans = (GenericApplicationContext) application;
                    beans.registerBean("testCommands", CommandBus.class, () -> commands, d -> d.setPrimary(true));
                    beans.registerBean("testQueries", QueryBus.class, () -> queries, d -> d.setPrimary(true));
                })
                .run(
                        "--server.port=0",
                        "--management.server.port=0",
                        "--asf.sandbox.container-cli=false",
                        "--asf.service-public-keys-dir=" + identities.resolve("public-keys"));
        var port = context.getEnvironment().getProperty("local.server.port");
        toolGateway = client(identities, ServiceName.TOOL_GATEWAY, port);
        controlPlane = client(identities, ServiceName.CONTROL_PLANE, port);
    }

    @AfterAll
    static void stop() {
        if (context != null) {
            context.close();
        }
    }

    private static HttpSandboxClient client(Path identities, ServiceName caller, String port) {
        var issuer = TokenIssuer.read(caller, identities.resolve("keys/" + caller.id() + ".key"), Clock.systemUTC());
        return new HttpSandboxClient(RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(new BearerTokenInterceptor(issuer, ServiceName.EXECUTION, Clock.systemUTC()))
                .build());
    }

    @BeforeEach
    void reset() {
        CONTAINERS.exists = true;
        CONTAINERS.failure = null;
        CONTAINERS.input = null;
        CONTAINERS.applied.clear();
        CONTAINERS.base = null;
        CONTAINERS.diff = BYTES;
    }

    @Test
    void createsASandboxFromTheBytesOfAChange() {
        toolGateway.create(new SandboxSpec(ID, "demo", new ChangeSet("abc", Patch.of(BYTES), true)));

        assertThat(CONTAINERS.base).isEqualTo("abc");
        assertThat(CONTAINERS.input).isEqualTo(BYTES);
    }

    @Test
    void createsASandboxFromTheHeadWithoutAChange() {
        toolGateway.create(new SandboxSpec(ID, "demo", null));

        assertThat(CONTAINERS.base).isEqualTo("head");
        assertThat(CONTAINERS.input).isNull();
    }

    @Test
    void sendsTheThreePatchesOfAMergeByteForByte() {
        var ours = Patch.of(new byte[] {1, 0, (byte) 0xFF});
        var theirs = Patch.of(BYTES);

        toolGateway.create(new SandboxSpec(
                ID, "demo", new ChangeSet("abc", ours), new SandboxMerge(Patch.of(new byte[] {2}), theirs)));

        assertThat(CONTAINERS.base).isEqualTo("abc");
        assertThat(CONTAINERS.applied).map(Patch::of).containsExactly(Patch.of(new byte[] {2}), theirs, ours);
    }

    @Test
    void namesTheFilesInConflict() {
        CONTAINERS.unmerged = "100644 a 2\tb ü.txt\0" + "100644 a 3\tb ü.txt\0" + "100644 a 3\ta.txt\0";
        assertThat(controlPlane.conflicts(ID)).containsExactly("a.txt", "b ü.txt");

        CONTAINERS.unmerged = "";
        assertThat(controlPlane.conflicts(ID)).isEmpty();
    }

    @Test
    void refusesABodyWithoutTheCommitThatItAppliesTo() {
        var identities = directory.resolve(".asf");
        var issuer = TokenIssuer.read(
                ServiceName.TOOL_GATEWAY, identities.resolve("keys/tool-gateway.key"), Clock.systemUTC());
        var status = RestClient.builder()
                .baseUrl("http://localhost:" + context.getEnvironment().getProperty("local.server.port"))
                .requestInterceptor(new BearerTokenInterceptor(issuer, ServiceName.EXECUTION, Clock.systemUTC()))
                .build()
                .put()
                .uri("/sandboxes/{run}/1?repository=demo", ID.runId().value())
                .body(BYTES)
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(400);
        assertThat(CONTAINERS.base).isNull();
    }

    @Test
    void returnsTheChangesByteForByte() {
        var changes = controlPlane.changes(ID).orElseThrow();

        assertThat(changes).isEqualTo(new ChangeSet("abc", Patch.of(BYTES)));
    }

    @Test
    void tellsAnEmptyChangeFromASandboxThatIsGone() {
        CONTAINERS.diff = new byte[0];
        assertThat(controlPlane.changes(ID)).contains(new ChangeSet("abc", Patch.of(new byte[0])));

        CONTAINERS.exists = false;
        assertThat(controlPlane.changes(ID)).isEmpty();
    }

    @Test
    void passesOnTheReasonOfEveryFailure() {
        var statuses = Map.of(
                SandboxFailure.Reason.REJECTED, Reason.REJECTED,
                SandboxFailure.Reason.LOST, Reason.LOST,
                SandboxFailure.Reason.UNAVAILABLE, Reason.UNAVAILABLE);
        statuses.forEach((thrown, expected) -> {
            CONTAINERS.failure = new SandboxFailure(thrown, "because of " + thrown);

            assertThatThrownBy(() -> controlPlane.changes(ID))
                    .isInstanceOfSatisfying(SandboxException.class, e -> assertThat(e.reason()).isEqualTo(expected))
                    .hasMessage("because of " + thrown);
        });
    }

    private static final class Containers implements ContainerRuntime {

        @Override
        public boolean answers() {
            return true;
        }

        boolean exists = true;
        SandboxFailure failure;
        String base;
        byte[] input;
        byte[] diff;
        String unmerged = "";
        final List<byte[]> applied = new ArrayList<>();

        @Override
        public void start(String name, String image, String baseCommit, List<String> egress) {
            base = baseCommit;
        }

        @Override
        public Optional<String> baseCommit(String name) {
            return exists ? Optional.of("abc") : Optional.empty();
        }

        @Override
        public void upload(String name, java.nio.file.Path checkout) {}

        @Override
        public ProgramResult run(String name, Program command) {
            return new ProgramResult(0, command.arguments().contains("--unmerged") ? unmerged : "", "", false, false);
        }

        @Override
        public RawResult runRaw(
                String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes) {
            if (failure != null) {
                throw failure;
            }
            if (command.contains("apply")) {
                input = stdin;
                applied.add(stdin);
                return new RawResult(0, new byte[0], "", false);
            }
            return new RawResult(0, diff, "", false);
        }

        @Override
        public List<EgressRecord> egress(String name) {
            return List.of();
        }

        @Override
        public void remove(String name) {}
    }
}
