package dev.asf.issuetracking.github;

import dev.asf.issuetracking.core.TrackerRefused;
import dev.asf.issuetracking.core.TrackerUnavailable;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.platform.github.GitHubApp;
import dev.asf.platform.github.GitHubHttp;
import dev.asf.platform.github.GitHubRefused;
import dev.asf.platform.github.GitHubUnavailable;
import dev.asf.platform.github.InstallationToken;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GitHub as the {@link IssueTracker}, with a token that can do nothing but read and write the issues of one
 * repository. Lists and writes go over REST, and what says whether something was edited over GraphQL.
 */
public class GitHubIssueTracker implements IssueTracker {

    private static final System.Logger LOG = System.getLogger(GitHubIssueTracker.class.getName());
    private static final int PAGE = 100;
    private static final int MAX_PAGES = 10;
    private static final int MAX_REMEMBERED = 1_000;
    /** A token is replaced this long before it expires. */
    private static final Duration MARGIN = Duration.ofMinutes(5);

    private static final String ISSUE_QUERY = """
            query($owner: String!, $name: String!, $number: Int!) {
              repository(owner: $owner, name: $name) {
                issue(number: $number) {
                  url title body state lastEditedAt
                  labels(first: 100) { nodes { name } }
                  timelineItems(last: 100, itemTypes: [LABELED_EVENT, RENAMED_TITLE_EVENT]) {
                    nodes {
                      __typename
                      ... on LabeledEvent {
                        id createdAt label { name }
                        actor { login ... on User { databaseId } ... on Bot { databaseId } }
                      }
                      ... on RenamedTitleEvent { createdAt }
                    }
                  }
                }
              }
            }
            """;

    private static final String COMMENTS_QUERY = """
            query($owner: String!, $name: String!, $number: Int!) {
              repository(owner: $owner, name: $name) {
                issue(number: $number) {
                  comments(last: 100) {
                    nodes {
                      databaseId body lastEditedAt
                      author { login ... on User { databaseId } ... on Bot { databaseId } }
                    }
                  }
                }
              }
            }
            """;

    private final GitHubApp app;
    private final GitHubHttp http;
    private final Clock clock;
    private final Pace pace;
    private final Map<String, InstallationToken> tokens = new ConcurrentHashMap<>();
    /** The repositories whose missing permission was reported: once is enough. */
    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    private record Remembered(Instant updatedAt, Optional<Issue> issue) {}

    private final Map<String, Remembered> remembered = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Remembered> eldest) {
            return size() > MAX_REMEMBERED;
        }
    };

    GitHubIssueTracker(GitHubApp app, GitHubHttp http, Clock clock, Pace pace) {
        this.app = app;
        this.http = http;
        this.clock = clock;
        this.pace = pace;
    }

    public static GitHubIssueTracker create(String apiUrl, String appId, PrivateKey key, Clock clock) {
        var json = JsonMapper.builder().build();
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var http = new GitHubHttp(apiUrl, client, json, Duration.ofSeconds(30), "asf-issue-tracking");
        // GitHub limits how fast content is created.
        return new GitHubIssueTracker(
                new GitHubApp(appId, key, http, json, clock), http, clock, new Pace(Duration.ofSeconds(1)));
    }

    @Override
    public List<ListedIssue> labelled(TrackedRepository repository) {
        return call(repository, token -> {
            var found = new ArrayList<ListedIssue>();
            var label = URLEncoder.encode(repository.label(), StandardCharsets.UTF_8).replace("+", "%20");
            for (var page = 1; page <= MAX_PAGES; page++) {
                var response = get(
                        "/repos/" + repository.tracker() + "/issues?state=open&per_page=" + PAGE + "&labels=" + label
                                + "&page=" + page,
                        token,
                        "list the issues of " + repository.tracker());
                for (var issue : response) {
                    if (issue.path("pull_request").isMissingNode()) {
                        found.add(new ListedIssue(
                                issue.path("number").asInt(), Instant.parse(issue.path("updated_at").asString())));
                    }
                }
                if (response.size() < PAGE) {
                    break;
                }
            }
            return found;
        });
    }

    @Override
    public Optional<Issue> read(TrackedRepository repository, ListedIssue listed) {
        var key = repository.tracker() + "#" + listed.number() + "/" + repository.label();
        synchronized (remembered) {
            var known = remembered.get(key);
            if (known != null && known.updatedAt().equals(listed.updatedAt())) {
                return known.issue();
            }
        }
        var read = readNow(repository, listed.number());
        synchronized (remembered) {
            remembered.put(key, new Remembered(listed.updatedAt(), read));
        }
        return read;
    }

    @Override
    public Optional<Issue> readNow(TrackedRepository repository, int number) {
        return call(repository, token -> {
            var issue = query(token, repository, number, ISSUE_QUERY, "read issue " + number).path("issue");
            if (issue.isMissingNode() || issue.isNull()) {
                return Optional.<Issue>empty();
            }
            var changed = instant(issue.path("lastEditedAt"));
            Label label = null;
            for (var event : issue.path("timelineItems").path("nodes")) {
                var at = instant(event.path("createdAt"));
                if ("RenamedTitleEvent".equals(event.path("__typename").asString(""))) {
                    changed = changed == null || at.isAfter(changed) ? at : changed;
                } else if (event.path("label").path("name").asString("").equalsIgnoreCase(repository.label())
                        && !event.path("actor").path("databaseId").isMissingNode()) {
                    // The events are oldest first, so the last one stays.
                    label = new Label(event.path("id").asString(), account(event.path("actor")), at);
                }
            }
            var labelled = false;
            for (var node : issue.path("labels").path("nodes")) {
                labelled |= node.path("name").asString("").equalsIgnoreCase(repository.label());
            }
            return Optional.of(new Issue(
                    number,
                    issue.path("url").asString(),
                    issue.path("title").asString(""),
                    issue.path("body").asString(""),
                    changed,
                    label,
                    "OPEN".equals(issue.path("state").asString("")),
                    labelled));
        });
    }

    @Override
    public List<IssueComment> commentsAfter(TrackedRepository repository, int number, long after) {
        return call(repository, token -> {
            var own = app.botLogin();
            var found = new ArrayList<IssueComment>();
            var comments = query(token, repository, number, COMMENTS_QUERY, "read the comments of issue " + number)
                    .path("issue").path("comments").path("nodes");
            for (var comment : comments) {
                var id = comment.path("databaseId").asLong();
                var author = comment.path("author");
                if (id <= after || author.isNull() || author.isMissingNode()) {
                    continue;
                }
                var login = author.path("login").asString("");
                found.add(new IssueComment(
                        id,
                        account(author),
                        comment.path("body").asString(""),
                        !comment.path("lastEditedAt").isNull() && !comment.path("lastEditedAt").isMissingNode(),
                        // GraphQL names a bot without the suffix that REST uses.
                        own.equals(login) || own.equals(login + "[bot]")));
            }
            return found;
        });
    }

    @Override
    public long post(TrackedRepository repository, int number, String body) {
        pace.await();
        return call(repository, token -> {
            requireUnlocked(repository, number, token);
            var response = http.send(
                    "POST", "/repos/" + repository.tracker() + "/issues/" + number + "/comments", token,
                    Map.of("body", body));
            if (!response.ok()) {
                throw http.failure(response, "comment on issue " + number + " of " + repository.tracker(), token);
            }
            return response.body().path("id").asLong();
        });
    }

    @Override
    public void edit(TrackedRepository repository, int number, long comment, String body) {
        pace.await();
        call(repository, token -> {
            requireUnlocked(repository, number, token);
            var response = http.send(
                    "PATCH", "/repos/" + repository.tracker() + "/issues/comments/" + comment, token,
                    Map.of("body", body));
            if (!response.ok()) {
                throw http.failure(response, "change a comment in " + repository.tracker(), token);
            }
            return null;
        });
    }

    @Override
    public Optional<Long> findOwn(TrackedRepository repository, int number, String marker) {
        return call(repository, token -> {
            var own = app.botLogin();
            for (var page = 1; page <= MAX_PAGES; page++) {
                var comments = get(
                        "/repos/" + repository.tracker() + "/issues/" + number + "/comments?per_page=" + PAGE
                                + "&page=" + page,
                        token,
                        "read the comments of issue " + number);
                for (var comment : comments) {
                    if (own.equals(comment.path("user").path("login").asString(""))
                            && comment.path("body").asString("").contains(marker)) {
                        return Optional.of(comment.path("id").asLong());
                    }
                }
                if (comments.size() < PAGE) {
                    break;
                }
            }
            return Optional.<Long>empty();
        });
    }

    /**
     * GitHub lets the App comment on a locked issue, and people locked it to end what is said there. An unchanged issue
     * costs nothing to ask for.
     */
    private void requireUnlocked(TrackedRepository repository, int number, String token) {
        var issue = get(
                "/repos/" + repository.tracker() + "/issues/" + number,
                token,
                "read issue " + number + " of " + repository.tracker());
        if (issue.path("locked").asBoolean(false)) {
            throw new TrackerRefused("Issue " + number + " of " + repository.tracker() + " is locked");
        }
    }

    private JsonNode get(String path, String token, String what) {
        var response = http.send("GET", path, token, null);
        if (!response.ok() || response.body() == null) {
            throw http.failure(response, what, token);
        }
        return response.body();
    }

    private JsonNode query(String token, TrackedRepository repository, int number, String query, String what) {
        var slash = repository.tracker().indexOf('/');
        return http.graphql(
                        token,
                        query,
                        Map.of(
                                "owner", repository.tracker().substring(0, slash),
                                "name", repository.tracker().substring(slash + 1),
                                "number", number),
                        what + " of " + repository.tracker())
                .path("repository");
    }

    private <T> T call(TrackedRepository repository, Function<String, T> work) {
        return translated(() -> work.apply(token(repository.tracker())));
    }

    private String token(String repository) {
        var known = tokens.get(repository);
        if (known != null && known.expiresAt() != null && clock.instant().isBefore(known.expiresAt().minus(MARGIN))) {
            return known.value();
        }
        var token = app.issueToken(repository);
        if (token.isEmpty()) {
            if (reported.add(repository)) {
                LOG.log(
                        System.Logger.Level.WARNING,
                        "The GitHub App has no permission for issues of {0}: give it the permission Issues read and "
                                + "write and accept it in the installation.",
                        repository);
            }
            // Not a refusal of an issue: once the permission is there, everything goes on.
            throw new TrackerUnavailable("No permission for the issues of " + repository);
        }
        reported.remove(repository);
        tokens.put(repository, token.get());
        return token.get().value();
    }

    private static <T> T translated(Supplier<T> work) {
        try {
            return work.get();
        } catch (GitHubUnavailable e) {
            throw new TrackerUnavailable(e.getMessage(), e);
        } catch (GitHubRefused e) {
            // Wrong credentials and settings of the App are no matter of one issue.
            if (e.status() == 401 || e.status() == 422) {
                throw new TrackerUnavailable(e.getMessage(), e);
            }
            throw new TrackerRefused(e.getMessage());
        }
    }

    private static TrackerAccount account(JsonNode node) {
        return new TrackerAccount(node.path("login").asString(""), node.path("databaseId").asLong());
    }

    private static Instant instant(JsonNode node) {
        var text = node.isMissingNode() || node.isNull() ? null : node.asString();
        return text == null ? null : Instant.parse(text);
    }
}
