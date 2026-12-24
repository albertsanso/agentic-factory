package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs {@code scripts/identities.sh}, which needs a shell and OpenSSL. */
class IdentitiesScriptTest {

    private static final Path SCRIPT = Path.of("../../scripts/identities.sh").toAbsolutePath().normalize();
    private static final Set<ServiceName> CALLERS = Set.of(
            ServiceName.CONTROL_PLANE, ServiceName.LLM_GATEWAY, ServiceName.TOOL_GATEWAY, ServiceName.AGENT_WORKER);

    @TempDir
    Path directory;

    private record Result(int exitCode, String output) {}

    private Result run(String... arguments) throws IOException, InterruptedException {
        return type("", arguments);
    }

    /** With this on its input, as somebody types it. */
    private Result type(String input, String... arguments) throws IOException, InterruptedException {
        var command = new ArrayList<>(List.of("sh", SCRIPT.toString()));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        try (var in = process.getOutputStream()) {
            in.write(input.getBytes(StandardCharsets.UTF_8));
        }
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Result(process.waitFor(), output.strip());
    }

    @Test
    void createsKeysThatCanBeReadAndUsed() throws Exception {
        assertThat(run("init").exitCode()).isZero();

        var publicKeys = PemKeys.publicKeys(directory.resolve(".asf/public-keys"), CALLERS);
        for (var service : CALLERS) {
            var issuer = TokenIssuer.read(service, directory.resolve(".asf/keys/" + service + ".key"), Clock.systemUTC());
            var verifier = new TokenVerifier(publicKeys, ServiceName.CONTROL_PLANE, Clock.systemUTC());
            assertThat(verifier.verify(issuer.issue(ServiceName.CONTROL_PLANE).value())).isEqualTo(service);
        }
        assertThat(directory.resolve(".asf/users.yaml")).hasContent("users: []");
    }

    @Test
    void onlyTheOwnerCanReadTheFiles() throws Exception {
        run("init");
        run("add-user", "alice", "operator");

        try (var files = Files.walk(directory.resolve(".asf"))) {
            assertThat(files).hasSizeGreaterThan(9).allSatisfy(file -> assertThat(
                            PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
                    .as(file.toString())
                    .isEqualTo(Files.isDirectory(file) ? "rwx------" : "rw-------"));
        }
    }

    @Test
    void aSecondInitChangesNothing() throws Exception {
        run("init");
        run("add-user", "alice", "operator");
        var before = contents();

        assertThat(run("init").exitCode()).isZero();

        assertThat(contents()).isEqualTo(before);
    }

    @Test
    void storesTheHashOfTheTokenThatItPrints() throws Exception {
        run("init");

        var alice = run("add-user", "alice", "operator");
        var bob = run("add-user", "bob", "requester");

        assertThat(alice.output()).matches("asf_[0-9a-f]{64}");
        assertThat(bob.output()).matches("asf_[0-9a-f]{64}").isNotEqualTo(alice.output());
        assertThat(directory.resolve(".asf/users.yaml")).hasContent("""
                users:
                  - name: "alice"
                    role: operator
                    token-sha256: %s
                  - name: "bob"
                    role: requester
                    token-sha256: %s
                """.formatted(sha256(alice.output()), sha256(bob.output())));
    }

    private PasswordHash passwordOf(String name) throws IOException {
        var entry = Files.readString(directory.resolve(".asf/users.yaml")).split("name: \"" + name + "\"")[1].split("- name")[0];
        return PasswordHash.parse(entry.split("password: \"")[1].split("\"")[0]);
    }

    @Test
    void storesAPasswordAsAHashThatJavaChecksAndReplacesOnlyThatOne() throws Exception {
        run("init");
        run("add-user", "alice", "operator", "security");
        run("add-user", "bob", "requester");
        var withoutPasswords = contents();

        assertThat(type("caf\u00e9 $HOME \"x\" 'y' \\n\n", "set-password", "alice").exitCode()).isZero();
        assertThat(type("the password of bob\n", "set-password", "bob").exitCode()).isZero();
        assertThat(passwordOf("alice").matches("caf\u00e9 $HOME \"x\" 'y' \\n")).isTrue();
        assertThat(type("another one of alice\n", "set-password", "alice").output()).isEmpty();

        assertThat(passwordOf("alice").matches("another one of alice")).isTrue();
        assertThat(passwordOf("alice").matches("the password of bob")).isFalse();
        assertThat(passwordOf("bob").matches("the password of bob")).isTrue();
        var users = Files.readString(directory.resolve(".asf/users.yaml"));
        assertThat(users).doesNotContain("another one", "of bob");
        assertThat(users.replaceAll("(?m)^ *password: .*\n", ""))
                .isEqualTo(withoutPasswords.get(directory.resolve(".asf/users.yaml")));
    }

    @Test
    void refusesAnEmptyPasswordAndAnUnknownUserAndChangesNothing() throws Exception {
        run("init");
        run("add-user", "alice", "operator");
        var before = contents();

        assertThat(type("\n", "set-password", "alice").exitCode()).isNotZero();
        assertThat(type("", "set-password", "alice").exitCode()).isNotZero();
        assertThat(type("x".repeat(201) + "\n", "set-password", "alice").exitCode()).isNotZero();
        assertThat(type("a password\n", "set-password", "ali").exitCode()).isNotZero();
        assertThat(type("a password\n", "set-password").exitCode()).isNotZero();

        assertThat(contents()).isEqualTo(before);
    }

    @Test
    void storesTheGitHubLoginOfAUserNextToTheApproverRoles() throws Exception {
        run("init");

        var alice = run("add-user", "alice", "requester", "code-owner", "--github", "Alice-1");
        var bob = run("add-user", "bob", "operator", "--github", "bob");

        assertThat(directory.resolve(".asf/users.yaml")).hasContent("""
                users:
                  - name: "alice"
                    role: requester
                    token-sha256: %s
                    approves: [code-owner]
                    github: Alice-1
                  - name: "bob"
                    role: operator
                    token-sha256: %s
                    github: bob
                """.formatted(sha256(alice.output()), sha256(bob.output())));
    }

    @Test
    void refusesAMalformedGitHubLoginAndChangesNothing() throws Exception {
        run("init");
        run("add-user", "alice", "operator");
        var before = contents();

        for (var login : new String[] {"-bob", "bob-", "b--b", "b_b", "b b", "bob/x", "x".repeat(40)}) {
            assertThat(run("add-user", "bob", "operator", "--github", login).exitCode()).as(login).isNotZero();
        }
        assertThat(run("add-user", "bob", "operator", "--github").exitCode()).isNotZero();

        assertThat(contents()).isEqualTo(before);
    }

    @Test
    void refusesANameThatExistsAndAnUnknownRole() throws Exception {
        run("init");
        run("add-user", "alice", "operator");
        var before = contents();

        assertThat(run("add-user", "alice", "requester").exitCode()).isNotZero();
        assertThat(run("add-user", "carol", "admin").exitCode()).isNotZero();
        assertThat(run("add-user", "a \"quoted\" name", "operator").exitCode()).isNotZero();

        assertThat(contents()).isEqualTo(before);
    }

    private Map<Path, String> contents() throws IOException {
        var contents = new LinkedHashMap<Path, String>();
        try (var files = Files.walk(directory)) {
            for (var file : files.filter(Files::isRegularFile).sorted().toList()) {
                contents.put(file, Files.readString(file));
            }
        }
        return contents;
    }

    private static String sha256(String text) throws NoSuchAlgorithmException {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
