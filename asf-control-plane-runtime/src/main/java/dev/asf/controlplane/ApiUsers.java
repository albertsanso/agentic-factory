package dev.asf.controlplane;

import dev.asf.platform.portal.PortalUsers;
import dev.asf.platform.security.PasswordHash;
import dev.asf.platform.security.InvalidTokenException;
import dev.asf.platform.web.Caller;
import dev.asf.platform.web.TokenAuthenticator;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.port.People;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * The users of the public API, from the file that {@code scripts/identities.sh} writes. It holds the SHA-256
 * hashes of their tokens, which is enough for a value of 32 random bytes, and a slow hash of the password with which
 * somebody signs in to the portal. No message repeats what the file
 * holds apart from names, in case somebody puts a token into it.
 */
final class ApiUsers implements TokenAuthenticator, PortalUsers, People {

    /** What API tokens start with, which tells them from the tokens of the services. */
    static final String PREFIX = "asf_";

    enum Role {
        REQUESTER("requester"),
        OPERATOR("operator"),
        AUDITOR("auditor"),
        /** A monitoring system, which reports alerts and can do nothing else. */
        MONITOR("monitor");

        private final String id;

        Role(String id) {
            this.id = id;
        }

        /** What a rule names to open an operation to users of this role. */
        String authority() {
            return "ROLE_" + id;
        }
    }

    /** {@code password} is null for a user who only calls the API. {@code sessionKey} is as in {@link PortalUser}. */
    private record User(
            String name,
            Role role,
            byte[] tokenHash,
            PasswordHash password,
            byte[] sessionKey,
            Set<String> approves,
            String github,
            String slack) {

        Caller caller() {
            return new Caller(name, "user " + name, List.of(role.authority()));
        }

        boolean isPerson() {
            return role != Role.MONITOR;
        }

        /** Operators and auditors work for the factory as a whole. */
        Person person() {
            return new Person(name, role != Role.REQUESTER, role == Role.OPERATOR, approves, password != null);
        }

        PortalUser inPortal() {
            return new PortalUser(caller(), role.id, approves.stream().sorted().toList(), sessionKey);
        }
    }

    private static final Pattern HASH = Pattern.compile("[0-9a-fA-F]{64}");
    /** As the workflow definitions write the roles of their gates. */
    private static final Pattern APPROVER_ROLE = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    /** A login on GitHub: up to 39 letters, digits and single hyphens, which neither start nor end it. */
    private static final Pattern GITHUB_LOGIN = Pattern.compile("[A-Za-z0-9]+(-[A-Za-z0-9]+)*");

    /** A member ID of Slack, which people cannot change as they can their e-mail address. */
    private static final Pattern SLACK_MEMBER = Pattern.compile("[UW][A-Z0-9]{2,31}");

    private static final Set<String> KEYS =
            Set.of("name", "role", "token-sha256", "password", "approves", "github", "slack");

    private final List<User> users;

    private ApiUsers(List<User> users) {
        this.users = users;
    }

    /** Reads and checks the whole file, so that a mistake stops the start and not a later request. */
    static ApiUsers read(Path file) {
        var where = file.toAbsolutePath().toString();
        var content = load(file, where);
        if (!(content instanceof Map<?, ?> top) || !top.keySet().equals(Set.of("users"))) {
            throw invalid(where, "the file must hold 'users' and nothing else");
        }
        var entries = top.get("users") == null ? List.of() : top.get("users");
        if (!(entries instanceof List<?> list)) {
            throw invalid(where, "'users' must be a list");
        }
        var users = new ArrayList<User>();
        for (int i = 0; i < list.size(); i++) {
            var user = user(where, i + 1, list.get(i));
            for (var earlier : users) {
                if (earlier.name().equals(user.name())) {
                    throw invalid(where, "there are two users '%s'".formatted(user.name()));
                }
                if (earlier.slack() != null && earlier.slack().equals(user.slack())) {
                    throw invalid(
                            where,
                            "users '%s' and '%s' have the same slack account".formatted(earlier.name(), user.name()));
                }
                if (MessageDigest.isEqual(earlier.tokenHash(), user.tokenHash())) {
                    throw invalid(
                            where, "users '%s' and '%s' have the same token".formatted(earlier.name(), user.name()));
                }
            }
            users.add(user);
        }
        return new ApiUsers(List.copyOf(users));
    }

    @Override
    public Caller authenticate(String token) {
        return find(sha256(token))
                .map(User::caller)
                .orElseThrow(() -> new InvalidTokenException("its API token is unknown"));
    }

    @Override
    public Optional<PortalUser> signIn(String name, String password) {
        var user = users.stream().filter(one -> one.name().equals(name)).findFirst();
        var stored = user.map(User::password).orElse(PasswordHash.OF_NOBODY);
        // Checked also if nobody has the name, or the time that it takes would tell who exists.
        return stored.matches(password) ? user.map(User::inPortal) : Optional.empty();
    }

    @Override
    public Optional<PortalUser> bySessionKey(byte[] key) {
        return users.stream()
                .filter(user -> MessageDigest.isEqual(user.sessionKey(), key))
                .findFirst()
                .map(User::inPortal);
    }

    @Override
    public boolean canSign(String name) {
        return users.stream().anyMatch(user -> user.name().equals(name) && user.password() != null);
    }

    @Override
    public Optional<PortalUser> byName(String name) {
        return users.stream().filter(user -> user.name().equals(name)).findFirst().map(User::inPortal);
    }

    private Optional<User> find(byte[] hash) {
        User found = null;
        // Every hash is compared, and each in constant time.
        for (var user : users) {
            if (MessageDigest.isEqual(user.tokenHash(), hash)) {
                found = user;
            }
        }
        return Optional.ofNullable(found);
    }

    @Override
    public Optional<Person> find(String name) {
        return users.stream().filter(user -> user.name().equals(name) && user.isPerson()).findFirst().map(User::person);
    }

    @Override
    public List<Person> all() {
        return users.stream()
                .filter(User::isPerson)
                .sorted(Comparator.comparing(User::name))
                .map(User::person)
                .toList();
    }

    /** The approver roles that the file gives to this user, wherever they count. */
    Set<String> rolesOf(String name) {
        return users.stream()
                .filter(user -> user.name().equals(name))
                .findFirst()
                .map(User::approves)
                .orElse(Set.of());
    }

    String loginOf(String name) {
        return users.stream()
                .filter(user -> user.name().equals(name))
                .findFirst()
                .map(User::github)
                .orElse(null);
    }

    /** The user whose login on GitHub this is, compared without case. */
    Optional<String> userOfLogin(String login) {
        return users.stream()
                .filter(user -> user.github() != null && user.github().equalsIgnoreCase(login))
                .findFirst()
                .map(User::name);
    }

    /** Where a login says who acts, as in issues, it can be that of one user only. */
    void requireDistinctLogins() {
        var owners = new java.util.HashMap<String, String>();
        for (var user : users) {
            if (user.github() == null) {
                continue;
            }
            var other = owners.put(user.github().toLowerCase(java.util.Locale.ROOT), user.name());
            if (other != null) {
                throw new IllegalStateException("The users '" + other + "' and '" + user.name()
                        + "' have the same github login. With issues in a repository, the login says who starts work, "
                        + "so give it to the user who submits.");
            }
        }
    }

    /** The approver roles that at least one user has. */
    Set<String> approverRoles() {
        return users.stream().flatMap(user -> user.approves().stream()).collect(Collectors.toUnmodifiableSet());
    }

    private static Object load(Path file, String where) {
        String text;
        try {
            text = Files.readString(file);
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("The users file %s is missing".formatted(where), e);
        } catch (IOException e) {
            throw new IllegalStateException("The users file %s cannot be read: %s".formatted(where, e), e);
        }
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            // Without the message of the parser, which quotes the file.
            var line = e instanceof MarkedYAMLException marked && marked.getProblemMark() != null
                    ? " at line " + (marked.getProblemMark().getLine() + 1)
                    : "";
            throw invalid(where, "it is not valid YAML" + line);
        }
    }

    private static User user(String where, int position, Object value) {
        var numbered = "entry " + position;
        if (!(value instanceof Map<?, ?> entry)) {
            throw invalid(where, numbered + " must be a user with a name, a role and a token-sha256");
        }
        if (!(entry.get("name") instanceof String name) || name.isBlank()) {
            throw invalid(where, numbered + " has no name");
        }
        var named = "user '%s' (%s)".formatted(name, numbered);
        if (!KEYS.containsAll(entry.keySet())) {
            throw invalid(where, named + " has a setting other than name, role, token-sha256, password, approves, github "
                    + "and slack");
        }
        Role role = null;
        for (var candidate : Role.values()) {
            if (candidate.id.equals(entry.get("role"))) {
                role = candidate;
            }
        }
        if (role == null) {
            throw invalid(where, named + " needs the role requester, operator, auditor or monitor");
        }
        if (!(entry.get("token-sha256") instanceof String hash) || !HASH.matcher(hash).matches()) {
            throw invalid(where, named + " needs a token-sha256 of 64 hexadecimal digits");
        }
        var approves = approves(where, named, entry);
        if (role == Role.AUDITOR && !approves.isEmpty()) {
            throw invalid(where, named + " is an auditor, who reads and decides nothing, so it cannot have approves");
        }
        var slack = slack(where, named, entry);
        // Somebody who asked for work and became an auditor could approve its specification in chat.
        if (role == Role.AUDITOR && slack != null) {
            throw invalid(where, named + " is an auditor, who reads and decides nothing, so it cannot have slack");
        }
        if (role == Role.MONITOR
                && (!approves.isEmpty() || slack != null || entry.containsKey("password") || entry.containsKey("github"))) {
            throw invalid(where, named + " is a monitor, which only reports alerts, so it has a name, a role and a "
                    + "token-sha256 and nothing else");
        }
        var tokenHash = HexFormat.of().parseHex(hash);
        var password = password(where, named, entry);
        return new User(
                name, role, tokenHash, password, sessionKey(tokenHash, entry.get("password")), approves,
                github(where, named, entry), slack);
    }

    private static String slack(String where, String named, Map<?, ?> entry) {
        if (!entry.containsKey("slack")) {
            return null;
        }
        if (!(entry.get("slack") instanceof String member) || !SLACK_MEMBER.matcher(member).matches()) {
            throw invalid(where, named + " needs slack to be a member ID of Slack, such as U012AB3CD");
        }
        return member;
    }

    /** A user with a chat account. */
    record ChatUser(String name, String slack, boolean operator) {}

    /** Those with a {@code slack} account. */
    List<ChatUser> withSlack() {
        return users.stream()
                .filter(user -> user.slack() != null)
                .map(user -> new ChatUser(user.name(), user.slack(), user.role() == Role.OPERATOR))
                .toList();
    }

    private static PasswordHash password(String where, String named, Map<?, ?> entry) {
        if (!entry.containsKey("password")) {
            return null;
        }
        if (entry.get("password") instanceof String stored) {
            try {
                return PasswordHash.parse(stored);
            } catch (IllegalArgumentException e) {
                // Answered below, without what the file holds: it could be a password.
            }
        }
        throw invalid(
                where,
                named + " has a password that is no hash: remove it and run scripts/identities.sh set-password "
                        + entry.get("name"));
    }

    /** Another token or another password makes another key. */
    private static byte[] sessionKey(byte[] tokenHash, Object password) {
        return sha256(HexFormat.of().formatHex(tokenHash) + " " + password);
    }

    private static String github(String where, String named, Map<?, ?> entry) {
        if (!entry.containsKey("github")) {
            return null;
        }
        if (!(entry.get("github") instanceof String login)
                || login.length() > 39
                || !GITHUB_LOGIN.matcher(login).matches()) {
            throw invalid(where, named + " needs github to be a login on GitHub, such as octocat");
        }
        return login;
    }

    private static Set<String> approves(String where, String named, Map<?, ?> entry) {
        if (!entry.containsKey("approves")) {
            return Set.of();
        }
        var problem = named + " needs approves to be a list of approver roles in lower case, such as [code-owner]";
        if (!(entry.get("approves") instanceof List<?> list)) {
            throw invalid(where, problem);
        }
        var roles = new HashSet<String>();
        for (var value : list) {
            if (!(value instanceof String role) || !APPROVER_ROLE.matcher(role).matches()) {
                throw invalid(where, problem);
            }
            if (role.equals(Gate.REQUESTER)) {
                throw invalid(where, named + " cannot have the approver role requester: this name is reserved for the "
                        + "person who submitted an intent");
            }
            roles.add(role);
        }
        return Set.copyOf(roles);
    }

    private static IllegalStateException invalid(String where, String problem) {
        return new IllegalStateException("%s: %s".formatted(where, problem));
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
