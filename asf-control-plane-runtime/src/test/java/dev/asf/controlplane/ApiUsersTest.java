package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.security.InvalidTokenException;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ApiUsersTest {

    private static final String HASH = "a".repeat(64);
    private static final String OTHER = "b".repeat(64);

    @TempDir
    Path directory;

    private Path file(String content) throws IOException {
        return Files.writeString(directory.resolve("users.yaml"), content);
    }

    private static String user(String name, String role, String hash) {
        return "  - name: %s\n    role: %s\n    token-sha256: %s\n".formatted(name, role, hash);
    }

    @Test
    void knowsTheHolderOfAToken() throws Exception {
        var token = "asf_" + "1".repeat(64);
        var hash = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        var users = ApiUsers.read(file("users:\n" + user("alice", "operator", hash)));

        var caller = users.authenticate(token);

        assertThat(caller.getName()).isEqualTo("alice");
        assertThat(caller.authorities()).containsExactly("ROLE_operator");
        assertThatThrownBy(() -> users.authenticate("asf_" + "2".repeat(64)))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageNotContaining("asf_");
        // As after the user was removed and the process started again.
        var without = ApiUsers.read(file("users: []\n"));
        assertThatThrownBy(() -> without.authenticate(token)).isInstanceOf(InvalidTokenException.class);
    }

    @ParameterizedTest
    @CsvSource({"'users: []'", "'users:'"})
    void acceptsAnEmptyList(String content) throws IOException {
        var users = ApiUsers.read(file(content));

        assertThatThrownBy(() -> users.authenticate("asf_x")).isInstanceOf(InvalidTokenException.class);
    }

    @Test
    void namesAMissingFile() {
        var file = directory.resolve("users.yaml");

        assertThatThrownBy(() -> ApiUsers.read(file)).hasMessageContaining(file.toString(), "missing");
    }

    @Test
    void namesTheEntryThatIsWrong() throws IOException {
        var alice = user("alice", "operator", HASH);

        rejects("users:\n" + user("bob", "admin", HASH), "user 'bob' (entry 1) needs the role");
        rejects("users:\n" + alice + user("alice", "requester", OTHER), "two users 'alice'");
        rejects("users:\n" + alice + user("bob", "requester", HASH), "'alice' and 'bob' have the same token");
        rejects("users:\n" + alice + user("' '", "requester", OTHER), "entry 2 has no name");
        rejects("users:\n  - role: requester\n    token-sha256: " + HASH + "\n", "entry 1 has no name");
        rejects("users:\n" + user("bob", "requester", "abc"), "user 'bob' (entry 1) needs a token-sha256");
        rejects("users:\n" + alice + "    token: x\n", "user 'alice' (entry 1) has a setting");
        rejects("users:\n  - alice\n", "entry 1 must be a user");
        rejects("people: []\n", "must hold 'users'");
        rejects("", "must hold 'users'");
    }

    @Test
    void refusesAPasswordThatIsNoHashWithoutRepeatingIt() throws IOException {
        var alice = user("alice", "operator", HASH);

        rejects("users:\n" + alice + "    password: hunter2-in-clear\n", "user 'alice' (entry 1) has a password that is no hash");
        rejects("users:\n" + alice + "    password: 12345\n", "has a password that is no hash");
        var file = file("users:\n" + alice + "    password: hunter2-in-clear\n");
        assertThatThrownBy(() -> ApiUsers.read(file)).satisfies(e -> assertThat(e.toString()).doesNotContain("hunter2"));
    }

    @Test
    void repeatsNothingOfTheFileThatCouldBeAToken() throws IOException {
        var token = "asf_" + "3".repeat(64);
        for (var content : new String[] {
            "users:\n" + user("bob", "requester", token),
            "users:\n" + user("bob", token, HASH),
            "users:\n  - name: bob\n    token: \"" + token
        }) {
            var file = file(content);
            assertThatThrownBy(() -> ApiUsers.read(file)).satisfies(e -> {
                assertThat(e.getMessage()).contains(file.toString()).doesNotContain(token);
                assertThat(e.getCause()).isNull();
            });
        }
    }

    private void rejects(String content, String problem) throws IOException {
        var file = file(content);
        assertThatThrownBy(() -> ApiUsers.read(file))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(file.toString())
                .hasMessageContaining(problem);
    }

    @Test
    void knowsTheApproverRolesOfAUser() throws IOException {
        var users = ApiUsers.read(file("users:\n"
                + user("alice", "requester", HASH) + "    approves: [code-owner, security]\n"
                + user("bob", "operator", OTHER)));

        assertThat(users.rolesOf("alice")).containsExactlyInAnyOrder("code-owner", "security");
        assertThat(users.rolesOf("bob")).isEmpty();
        assertThat(users.rolesOf("nobody")).isEmpty();
        assertThat(users.approverRoles()).containsExactlyInAnyOrder("code-owner", "security");
    }

    @ParameterizedTest
    @CsvSource({"'approves: code-owner'", "'approves:'", "'approves: [\"\"]'", "'approves: [Code Owner]'",
            "'approves: [7]'", "'approves: [code-owner-]'"})
    void refusesAMalformedApproverRoleAndNamesTheEntry(String setting) throws IOException {
        var content = "users:\n" + user("alice", "operator", HASH) + "    " + setting + "\n";

        assertThatThrownBy(() -> ApiUsers.read(file(content)))
                .hasMessageContaining("user 'alice' (entry 1) needs approves to be a list of approver roles");
    }

    @Test
    void knowsTheGitHubLoginOfAUser() throws IOException {
        var users = ApiUsers.read(file("users:\n"
                + user("alice", "requester", HASH) + "    github: Alice-1\n"
                + user("bob", "operator", OTHER)));

        assertThat(users.loginOf("alice")).isEqualTo("Alice-1");
        assertThat(users.loginOf("bob")).isNull();
        assertThat(users.loginOf("nobody")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"'github: -alice'", "'github: alice-'", "'github: a--b'", "'github: \"a b\"'", "'github: [alice]'",
            "'github: a_b'", "'github: '", "'github: 1234567890123456789012345678901234567890x'"})
    void refusesAMalformedGitHubLoginAndNamesTheUser(String setting) throws IOException {
        var content = "users:\n" + user("alice", "operator", HASH) + "    " + setting + "\n";

        assertThatThrownBy(() -> ApiUsers.read(file(content)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("user 'alice' (entry 1) needs github to be a login on GitHub");
    }

    @Test
    void findsTheUserOfAGitHubLoginWithoutCaseAndRefusesASharedOneOnlyWhereIssuesAre() throws IOException {
        var users = ApiUsers.read(file("users:\n"
                + user("alice", "requester", HASH) + "    github: Alice-1\n"
                + user("boss", "operator", OTHER) + "    github: alice-1\n"));
        var issues = new IssueSettings(java.util.List.of(
                new dev.asf.issuetracking.core.domain.model.TrackedRepository("demo", "acme/demo", "factory", 5)));
        var none = new IssueSettings(java.util.List.of());
        var configuration = new IssueConfiguration();

        assertThat(users.userOfLogin("ALICE-1")).contains("alice");
        assertThat(users.userOfLogin("nobody")).isEmpty();
        configuration.trackerAccounts(users, none);
        assertThatThrownBy(() -> configuration.trackerAccounts(users, issues))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'alice'")
                .hasMessageContaining("'boss'");
    }

    @Test
    void aUsersFileFromBeforeTheGitHubLoginStillLoads() throws IOException {
        var users = ApiUsers.read(file("users:\n" + user("alice", "operator", HASH) + "    approves: [code-owner]\n"));

        assertThat(users.rolesOf("alice")).containsExactly("code-owner");
        assertThat(users.loginOf("alice")).isNull();
    }

    @Test
    void warnsAboutARoleOfAGateThatNobodyHas() {
        var gate = new CompiledWorkflow.Gate(
                "implement", Map.of("code-owner", new RiskTier(2), "security", new RiskTier(3)));
        var workflow = new CompiledWorkflow(
                "simple", "1.1.0", List.of(new CompiledWorkflow.Stage("implement", "coder", null, gate)));

        assertThat(WorkflowConfiguration.rolesNobodyHas(workflow, Set.of("code-owner")))
                .singleElement()
                .asString()
                .contains("'security'", "'implement'", "simple@1.1.0");
        assertThat(WorkflowConfiguration.rolesNobodyHas(workflow, Set.of("code-owner", "security")))
                .isEmpty();
    }

    @Test
    void saysNothingAboutTheRequesterWhoIsNoRoleOfAUser() {
        var gate = new CompiledWorkflow.Gate("specify", Map.of("requester", RiskTier.LOWEST));
        var workflow = new CompiledWorkflow(
                "simple", "2.0.0", List.of(new CompiledWorkflow.Stage("specify", "analyst", null, gate)));

        assertThat(WorkflowConfiguration.rolesNobodyHas(workflow, Set.of())).isEmpty();
    }

    @Test
    void saysNothingAboutARoleOfReleasesAsTheDefaultProjectHasNone() {
        var workflow = new CompiledWorkflow(
                "standard", "1.2.0", List.of(new CompiledWorkflow.Stage("implement", "coder", null, null)),
                CompiledWorkflow.Result.CHANGE, null, null,
                new CompiledWorkflow.Release(List.of("release-manager"), false, false));

        assertThat(WorkflowConfiguration.rolesNobodyHas(workflow, Set.of())).isEmpty();
    }

    @Test
    void refusesTheReservedApproverRoleRequester() throws IOException {
        var content = "users:\n" + user("heidi", "operator", HASH) + "    approves: [code-owner, requester]\n";

        assertThatThrownBy(() -> ApiUsers.read(file(content)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("user 'heidi' (entry 1)")
                .hasMessageContaining("reserved");
    }

    @Test
    void readsWhatTheScriptWrites() {
        var identities = Identities.in(directory);
        identities.addUser("alice", "requester", "code-owner", "security");
        identities.addUser("bob", "operator");
        identities.addUser("carol", "requester", "security");

        var users = ApiUsers.read(identities.users());

        assertThat(users.rolesOf("alice")).containsExactlyInAnyOrder("code-owner", "security");
        assertThat(users.rolesOf("bob")).isEmpty();
        assertThat(users.rolesOf("carol")).containsExactly("security");
        assertThatThrownBy(() -> identities.addUser("dan", "requester", "Code Owner"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void readsTheRoleAuditorAndRefusesApprovesForIt() throws IOException {
        var identities = Identities.in(directory);
        var token = identities.addUser("erin", "auditor");
        var users = ApiUsers.read(identities.users());

        assertThat(users.authenticate(token).authorities()).containsExactly("ROLE_auditor");
        assertThatThrownBy(() -> identities.addUser("gina", "auditor", "code-owner"))
                .isInstanceOf(IllegalStateException.class);

        var content = "users:\n" + user("heidi", "auditor", HASH) + "    approves: [code-owner]\n";
        assertThatThrownBy(() -> ApiUsers.read(file(content)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("user 'heidi' (entry 1)")
                .hasMessageContaining("auditor");
    }

    @Test
    void knowsWhoHasASlackAccount() throws IOException {
        var users = ApiUsers.read(file("users:\n"
                + user("alice", "operator", HASH) + "    slack: U012AB3CD\n"
                + user("bob", "requester", OTHER)));

        assertThat(users.withSlack()).containsExactly(new ApiUsers.ChatUser("alice", "U012AB3CD", true));
    }

    @ParameterizedTest
    @CsvSource({"'slack: alice@example.com'", "'slack: u012ab3cd'", "'slack: C012AB3CD'", "'slack: [U012AB3CD]'",
            "'slack: '"})
    void refusesWhatIsNoSlackMemberIdAndNamesTheUser(String setting) throws IOException {
        var file = file("users:\n" + user("alice", "requester", HASH) + "    " + setting + "\n");

        assertThatThrownBy(() -> ApiUsers.read(file))
                .hasMessageContaining("user 'alice' (entry 1) needs slack to be a member ID of Slack");
    }

    @Test
    void refusesOneSlackAccountForTwoUsersAndForAnAuditor() throws IOException {
        var slack = "    slack: U012AB3CD\n";

        rejects(
                "users:\n" + user("alice", "operator", HASH) + slack + user("bob", "requester", OTHER) + slack,
                "users 'alice' and 'bob' have the same slack account");
        rejects("users:\n" + user("ada", "auditor", HASH) + slack, "user 'ada' (entry 1) is an auditor");
    }
}
