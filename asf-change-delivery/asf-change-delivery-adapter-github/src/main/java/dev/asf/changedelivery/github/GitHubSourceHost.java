package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.FeedbackText;
import dev.asf.changedelivery.core.LinesRefused;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.platform.github.GitHubApp;
import dev.asf.platform.github.GitHubHttp;
import dev.asf.platform.github.Redaction;
import dev.asf.platform.github.PemKeys;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Locale;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** GitHub as the {@link SourceHost}: the credential of the App, and pull requests through the REST API. */
public class GitHubSourceHost implements SourceHost {

    private static final System.Logger LOG = System.getLogger(GitHubSourceHost.class.getName());
    private static final int MAX_PAGES = 5;

    private final DeliveryApp app;
    private final DeliveryHttp http;
    /** The permissions that were reported missing, per repository: once is enough. */
    private final java.util.Set<String> reported = java.util.concurrent.ConcurrentHashMap.newKeySet();

    GitHubSourceHost(DeliveryApp app, DeliveryHttp http) {
        this.app = app;
        this.http = http;
    }

    /** Reads the key of the App from {@code keyFile}. */
    public static GitHubSourceHost create(String apiUrl, String appId, Path keyFile, Clock clock) {
        String pem;
        try {
            pem = Files.readString(keyFile);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("The key of the GitHub App cannot be read: " + keyFile, e);
        }
        return create(apiUrl, appId, PemKeys.privateKey(pem), clock);
    }

    public static GitHubSourceHost create(String apiUrl, String appId, java.security.PrivateKey key, Clock clock) {
        var json = JsonMapper.builder().build();
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        var http = new GitHubHttp(apiUrl, client, json, Duration.ofSeconds(30), "asf-change-delivery");
        return new GitHubSourceHost(
                new DeliveryApp(new GitHubApp(appId, key, http, json, clock)), new DeliveryHttp(http));
    }

    @Override
    public Credential credential(String repository) {
        return app.installationToken(repository);
    }

    @Override
    public String defaultBranch(Credential credential, String repository) {
        var token = token(credential);
        var response = http.send("GET", "/repos/" + repository, token, null);
        if (!response.ok()) {
            throw http.failure(response, "read " + repository, token);
        }
        return response.body().path("default_branch").asString("main");
    }

    @Override
    public PullRequest openPullRequest(
            Credential credential, String repository, String branch, String base, String title, String body) {
        var token = token(credential);
        var existing = find(repository, branch, "all", token);
        if (existing != null) {
            return existing;
        }
        var request = new LinkedHashMap<String, Object>();
        request.put("title", title);
        request.put("head", branch);
        request.put("base", base);
        request.put("body", body);
        request.put("draft", false);
        var created = http.send("POST", "/repos/" + repository + "/pulls", token, request);
        if (created.ok()) {
            return pullRequest(created.body());
        }
        if (created.status() == 422) {
            // Opened by a delivery that crashed after it, or at the same time.
            var raced = find(repository, branch, "all", token);
            if (raced != null) {
                return raced;
            }
        }
        throw http.failure(created, "open a pull request for " + branch + " in " + repository, token);
    }

    @Override
    public void withdraw(Credential credential, String repository, String branch, boolean deleteBranch) {
        var token = token(credential);
        for (var node : list(repository, branch, "open", token)) {
            var closed = http.send(
                    "PATCH", "/repos/" + repository + "/pulls/" + node.path("number").asInt(), token,
                    java.util.Map.of("state", "closed"));
            if (!closed.ok()) {
                throw http.failure(closed, "close the pull request of " + branch + " in " + repository, token);
            }
        }
        if (!deleteBranch) {
            return;
        }
        var deleted = http.send("DELETE", "/repos/" + repository + "/git/refs/heads/" + branch, token, null);
        // Already gone: 404, or 422 for a reference that does not exist.
        if (!deleted.ok() && deleted.status() != 404 && deleted.status() != 422) {
            throw http.failure(deleted, "delete the branch " + branch + " in " + repository, token);
        }
    }

    @Override
    public PullRequestState pullRequest(Credential credential, String repository, int number) {
        var token = token(credential);
        var response = get("/repos/" + repository + "/pulls/" + number, token, "read pull request " + number + " of " + repository);
        var node = response.body();
        var merged = node.path("merged").asBoolean(false);
        var head = node.path("head").path("repo");
        return new PullRequestState(
                "open".equals(node.path("state").asString("")),
                merged,
                merged ? node.path("merge_commit_sha").asString(null) : null,
                node.path("head").path("sha").asString(),
                node.path("base").path("ref").asString(),
                node.path("mergeable_state").asString("unknown"),
                merged ? login(node.path("merged_by")) : null,
                head.isMissingNode() || head.isNull() ? null : head.path("full_name").asString(null),
                login(node.path("user")),
                node.path("title").asString(null),
                node.path("body").asString(null),
                node.path("html_url").asString(null),
                node.path("draft").asBoolean(false));
    }

    @Override
    public MergeAnswer merge(
            Credential credential,
            String repository,
            int number,
            String head,
            String method,
            String title,
            String message) {
        var token = token(credential);
        var request = new LinkedHashMap<String, Object>();
        request.put("sha", head);
        request.put("merge_method", method);
        request.put("commit_title", title);
        request.put("commit_message", message);
        var response = http.send("PUT", "/repos/" + repository + "/pulls/" + number + "/merge", token, request);
        if (response.ok() && response.body() != null && response.body().path("merged").asBoolean(false)) {
            return new MergeAnswer.Merged(response.body().path("sha").asString(null));
        }
        if (response.status() == 409) {
            return new MergeAnswer.HeadMoved();
        }
        var failure = http.failure(response, "merge pull request " + number + " of " + repository, token);
        var status = response.status();
        if ((status == 405 || status == 403 || status == 422) && !GitHubHttp.rateLimited(response)) {
            // GitHub names the rule that refused on the lines after the first, which alone tells people nothing.
            var said = response.body() == null ? "" : response.body().path("message").asString("");
            return new MergeAnswer.Refused("GitHub refused to merge pull request %d of %s (HTTP %d): %s"
                    .formatted(number, repository, status, Redaction.summary(said, token, 5)));
        }
        throw failure;
    }

    @Override
    public String ownLogin() {
        return app.botLogin();
    }

    /**
     * The event is always {@code COMMENT}: nothing that is passed in can make the review approve or request changes.
     * GitHub refuses the whole review for one comment on a line that its diff does not show.
     */
    @Override
    public String postReview(
            Credential credential,
            String repository,
            int number,
            String commit,
            String body,
            List<LineComment> comments) {
        var token = token(credential);
        var request = new LinkedHashMap<String, Object>();
        request.put("commit_id", commit);
        request.put("body", body);
        request.put("event", "COMMENT");
        request.put("comments", comments.stream()
                .map(comment -> java.util.Map.of(
                        "path", comment.path(), "line", comment.line(), "side", "RIGHT", "body", comment.body()))
                .toList());
        var response = http.send(
                "POST", "/repos/" + repository + "/pulls/" + number + "/reviews", token, request);
        if (response.ok()) {
            return response.body().path("html_url").asString();
        }
        var failure = http.failure(response, "review pull request " + number + " of " + repository, token);
        if (response.status() == 422 && !comments.isEmpty()) {
            throw new LinesRefused(failure.getMessage());
        }
        throw failure;
    }

    @Override
    public List<CommitSummary> commitsSince(
            Credential credential, String repository, String since, String head, int max) {
        var token = token(credential);
        if (since == null) {
            var response = get("/repos/" + repository + "/commits/" + head, token,
                    "read commit " + head + " of " + repository);
            return List.of(summary(response.body()));
        }
        var response = get("/repos/" + repository + "/compare/" + since + "..." + head, token,
                "compare " + since + " with " + head + " in " + repository);
        var commits = new ArrayList<CommitSummary>();
        response.body().path("commits").forEach(node -> commits.add(summary(node)));
        return List.copyOf(commits.subList(Math.max(0, commits.size() - max), commits.size()));
    }

    @Override
    public String commit(Credential credential, String repository, String ref) {
        var token = token(credential);
        return get("/repos/" + repository + "/commits/" + ref, token, "read the commit " + ref + " of " + repository)
                .body()
                .path("sha")
                .asString();
    }

    @Override
    public Optional<String> taggedCommit(Credential credential, String repository, String tag) {
        var token = token(credential);
        var what = "read the tag " + tag + " of " + repository;
        var reference = http.send("GET", "/repos/" + repository + "/git/ref/tags/" + tag, token, null);
        if (reference.status() == 404) {
            return Optional.empty();
        }
        if (!reference.ok()) {
            throw http.failure(reference, what, token);
        }
        var object = reference.body().path("object");
        if (!"tag".equals(object.path("type").asString(""))) {
            return Optional.of(object.path("sha").asString());
        }
        var annotated = get("/repos/" + repository + "/git/tags/" + object.path("sha").asString(), token, what);
        return Optional.of(annotated.body().path("object").path("sha").asString());
    }

    /** The tag object first and then its reference, which alone makes it a tag. */
    @Override
    public boolean createTag(
            Credential credential, String repository, String tag, String commit, String message) {
        var token = token(credential);
        var what = "create the tag " + tag + " in " + repository;
        var object = http.send(
                "POST", "/repos/" + repository + "/git/tags", token,
                Map.of("tag", tag, "message", message, "object", commit, "type", "commit"));
        if (!object.ok()) {
            throw http.failure(object, what, token);
        }
        var reference = http.send(
                "POST", "/repos/" + repository + "/git/refs", token,
                Map.of("ref", "refs/tags/" + tag, "sha", object.body().path("sha").asString()));
        if (reference.ok()) {
            return true;
        }
        if (reference.status() == 422 && taggedCommit(credential, repository, tag).isPresent()) {
            return false;
        }
        throw http.failure(reference, what, token);
    }

    /** Page by page until the platform has given as many as it counts: a comparison is never cut. */
    @Override
    public Comparison compare(Credential credential, String repository, String base, String head) {
        var token = token(credential);
        var what = "compare " + base + " with " + head + " in " + repository;
        var path = "/repos/" + repository + "/compare/" + base + "..." + head + "?per_page=100&page=";
        var commits = new LinkedHashMap<String, ComparedCommit>();
        Comparison.Relation relation = null;
        var total = 0;
        for (var page = 1; relation == null || commits.size() < total; page++) {
            var body = get(path + page, token, what).body();
            if (relation == null) {
                relation = Comparison.Relation.valueOf(body.path("status").asString("").toUpperCase(Locale.ROOT));
                total = body.path("total_commits").asInt(0);
            }
            var before = commits.size();
            for (var node : body.path("commits")) {
                var summary = summary(node);
                commits.put(summary.sha(), new ComparedCommit(
                        summary.sha(),
                        node.path("parents").valueStream()
                                .map(parent -> parent.path("sha").asString())
                                .toList(),
                        summary.subject(),
                        summary.author()));
            }
            if (commits.size() == before && commits.size() < total) {
                throw new TransientDeliveryException("GitHub gave %d of %d commits when asked to %s"
                        .formatted(commits.size(), total, what));
            }
        }
        refuseLongRange(commits, head, what);
        return new Comparison(relation, List.copyOf(commits.values()));
    }

    private static void refuseLongRange(Map<String, ComparedCommit> commits, String head, String what) {
        var length = 0;
        for (var commit = commits.get(head); commit != null; ) {
            if (++length > MAX_FIRST_PARENTS) {
                throw new DeliveryRefused("More than %d commits follow each other when asked to %s: that is too much for one release"
                        .formatted(MAX_FIRST_PARENTS, what));
            }
            commit = commit.parents().isEmpty() ? null : commits.get(commit.parents().getFirst());
        }
    }

    @Override
    public List<LinkedPullRequest> pullRequestsOf(Credential credential, String repository, String commit) {
        var token = token(credential);
        return pages("/repos/" + repository + "/commits/" + commit + "/pulls", token,
                        "read the pull requests of commit " + commit + " of " + repository).stream()
                .map(node -> {
                    var merged = node.path("merged_at").isString();
                    return new LinkedPullRequest(
                            node.path("number").asInt(),
                            node.path("html_url").asString(null),
                            node.path("title").asString(""),
                            merged,
                            node.path("base").path("ref").asString(null),
                            merged ? node.path("merge_commit_sha").asString(null) : null);
                })
                .toList();
    }

    private static CommitSummary summary(JsonNode node) {
        var git = node.path("commit");
        var login = login(node.path("author"));
        return new CommitSummary(
                node.path("sha").asString(),
                git.path("message").asString("").lines().findFirst().orElse(""),
                login != null ? login : git.path("author").path("name").asString(null),
                login);
    }

    @Override
    public List<CommitComment> commitComments(Credential credential, String repository, String commit) {
        var token = token(credential);
        return pages("/repos/" + repository + "/commits/" + commit + "/comments", token,
                        "read the comments of commit " + commit + " of " + repository).stream()
                .map(node -> new CommitComment(
                        login(node.path("user")), node.path("body").asString(""), node.path("html_url").asString(null)))
                .toList();
    }

    @Override
    public String commentOnCommit(Credential credential, String repository, String commit, String body) {
        var token = token(credential);
        var response = http.send(
                "POST", "/repos/" + repository + "/commits/" + commit + "/comments", token,
                java.util.Map.of("body", body));
        if (!response.ok()) {
            throw http.failure(response, "comment on commit " + commit + " of " + repository, token);
        }
        return response.body().path("html_url").asString();
    }

    @Override
    public List<Commit> commits(Credential credential, String repository, int number) {
        var token = token(credential);
        var commits = new ArrayList<Commit>();
        for (var node : pages("/repos/" + repository + "/pulls/" + number + "/commits", token,
                "read the commits of pull request " + number + " of " + repository)) {
            var git = node.path("commit");
            commits.add(new Commit(
                    node.path("sha").asString(),
                    login(node.path("author")),
                    git.path("author").path("name").asString(null),
                    login(node.path("committer")),
                    git.path("committer").path("name").asString(null),
                    node.path("parents").valueStream()
                            .map(parent -> parent.path("sha").asString())
                            .toList()));
        }
        return commits;
    }

    @Override
    public List<Review> reviews(Credential credential, String repository, int number) {
        var token = token(credential);
        var base = "/repos/" + repository + "/pulls/" + number;
        var reviews = new ArrayList<Review>();
        for (var node : pages(base + "/reviews", token, "read the reviews of pull request " + number + " of " + repository)) {
            var id = node.path("id").asLong();
            var state = node.path("state").asString("");
            var comments = new ArrayList<ReviewComment>();
            if ("CHANGES_REQUESTED".equals(state)) {
                for (var comment : pages(base + "/reviews/" + id + "/comments", token,
                        "read the comments of a review of pull request " + number + " of " + repository)) {
                    var line = comment.path("line").isNumber()
                            ? comment.path("line").asInt()
                            : comment.path("original_line").isNumber() ? comment.path("original_line").asInt() : null;
                    comments.add(new ReviewComment(
                            comment.path("path").asString(null), line, comment.path("body").asString("")));
                }
            }
            reviews.add(new Review(
                    id, login(node.path("user")), state, node.path("body").asString(""), comments,
                    node.path("html_url").asString(null)));
        }
        return reviews;
    }

    @Override
    public boolean canWrite(Credential credential, String repository, String login) {
        var token = token(credential);
        var response = http.send(
                "GET",
                "/repos/" + repository + "/collaborators/" + URLEncoder.encode(login, StandardCharsets.UTF_8)
                        + "/permission",
                token,
                null);
        if (response.status() == 404) {
            return false;
        }
        if (!response.ok()) {
            throw http.failure(response, "read the permission of " + login + " on " + repository, token);
        }
        return switch (response.body().path("permission").asString("")) {
            case "admin", "maintain", "write" -> true;
            default -> false;
        };
    }

    @Override
    public String branchHead(Credential credential, String repository, String branch) {
        var token = token(credential);
        var response = get(
                "/repos/" + repository + "/branches/" + URLEncoder.encode(branch, StandardCharsets.UTF_8).replace("%2F", "/"),
                token,
                "read the branch " + branch + " of " + repository);
        return response.body().path("commit").path("sha").asString();
    }

    @Override
    public String mergeBase(Credential credential, String repository, String base, String head) {
        var token = token(credential);
        var response = get(
                "/repos/" + repository + "/compare/" + base + "..." + head + "?per_page=1",
                token,
                "compare " + base + " with " + head + " in " + repository);
        return response.body().path("merge_base_commit").path("sha").asString();
    }

    /**
     * The checks and the commit statuses of {@code commit}. A 403 on either is a permission that the installation
     * has not accepted: the pull request is followed without them, and the log says so once per repository.
     */
    @Override
    public List<Check> checks(Credential credential, String repository, String commit, LogSize size) {
        var token = token(credential);
        var checks = new ArrayList<Check>();
        var runs = http.send("GET", "/repos/" + repository + "/commits/" + commit + "/check-runs?per_page=100", token, null);
        if (!missingPermission(runs, repository, "checks")) {
            if (!runs.ok()) {
                throw http.failure(runs, "read the checks of " + commit + " in " + repository, token);
            }
            for (var run : runs.body().path("check_runs")) {
                var completed = "completed".equals(run.path("status").asString(""));
                var conclusion = run.path("conclusion").asString("");
                var failed = completed && switch (conclusion) {
                    case "failure", "timed_out", "action_required" -> true;
                    default -> false;
                };
                var output = run.path("output");
                var summary = Stream.of(output.path("title").asString(null), output.path("summary").asString(null))
                        .filter(text -> text != null && !text.isBlank())
                        .collect(Collectors.joining("\n"));
                String log = null;
                if (failed && "github-actions".equals(run.path("app").path("slug").asString(""))) {
                    log = log(repository, run.path("id").asLong(), size, token);
                }
                checks.add(new Check(
                        run.path("name").asString(), completed, failed, summary.isEmpty() ? null : summary, log,
                        completed && !conclusion.isEmpty() ? conclusion : null,
                        run.path("check_suite").path("id").asLong(0),
                        run.path("html_url").asString(null)));
            }
        }
        var statuses = http.send("GET", "/repos/" + repository + "/commits/" + commit + "/status?per_page=100", token, null);
        if (missingPermission(statuses, repository, "statuses")) {
            return checks;
        }
        if (!statuses.ok()) {
            throw http.failure(statuses, "read the statuses of " + commit + " in " + repository, token);
        }
        for (var status : statuses.body().path("statuses")) {
            var state = status.path("state").asString("");
            var description = status.path("description").asString(null);
            var target = status.path("target_url").asString(null);
            checks.add(new Check(
                    status.path("context").asString(),
                    !"pending".equals(state),
                    "failure".equals(state) || "error".equals(state),
                    Stream.of(description, target).filter(text -> text != null && !text.isBlank())
                            .collect(Collectors.joining("\n")),
                    null,
                    switch (state) {
                        case "pending" -> null;
                        case "success" -> "success";
                        default -> "failure";
                    },
                    0,
                    target));
        }
        return checks;
    }

    /**
     * The workflow runs of {@code commit}: the latest attempt of each. A 403 is a permission that the installation
     * has not accepted, as for checks.
     */
    @Override
    public List<Build> builds(Credential credential, String repository, String commit) {
        var token = token(credential);
        var response = http.send(
                "GET", "/repos/" + repository + "/actions/runs?head_sha=" + commit + "&per_page=100", token, null);
        if (missingPermission(response, repository, "actions")) {
            return List.of();
        }
        if (!response.ok()) {
            throw http.failure(response, "read the builds of " + commit + " in " + repository, token);
        }
        var builds = new ArrayList<Build>();
        for (var run : response.body().path("workflow_runs")) {
            builds.add(new Build(
                    run.path("id").asLong(),
                    run.path("check_suite_id").asLong(0),
                    run.path("run_attempt").asInt(1),
                    "completed".equals(run.path("status").asString(""))));
        }
        return builds;
    }

    @Override
    public boolean rerun(String repository, long build) {
        var credential = app.rerunToken(repository);
        if (credential.isEmpty()) {
            notAllowedToRerun(repository);
            return false;
        }
        var token = credential.get().token();
        var response = http.send(
                "POST", "/repos/" + repository + "/actions/runs/" + build + "/rerun-failed-jobs", token, null);
        if (response.ok()) {
            return true;
        }
        if (response.status() == 422 || response.status() == 403 && !GitHubHttp.rateLimited(response)) {
            if (response.status() == 403) {
                notAllowedToRerun(repository);
            }
            return false;
        }
        throw http.failure(response, "run a build of " + repository + " again", token);
    }

    private void notAllowedToRerun(String repository) {
        if (reported.add(repository + ":rerun")) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "The GitHub App may not run builds of {0} again, so a flaky failure there is taken for a broken "
                            + "build. Give the App the permission Actions read and write and accept it in the "
                            + "installation.",
                    repository);
        }
    }

    @Override
    public Optional<Credential> deploymentCredential(String repository) {
        var credential = app.deploymentToken(repository);
        if (credential.isEmpty()) {
            notAllowedToReadDeployments(repository);
        }
        return credential.map(Credential.class::cast);
    }

    @Override
    public List<Deployment> deployments(Credential credential, String repository) {
        return deploymentList(
                        "/repos/" + repository + "/deployments?per_page=100", credential, repository,
                        "read the deployments of " + repository)
                .stream()
                .map(node -> new Deployment(
                        node.path("id").asLong(),
                        node.path("sha").asString(),
                        node.path("environment").asString(""),
                        Instant.parse(node.path("created_at").asString())))
                .toList();
    }

    @Override
    public List<DeploymentStatus> deploymentStatuses(Credential credential, String repository, long deployment) {
        return deploymentList(
                        "/repos/" + repository + "/deployments/" + deployment + "/statuses?per_page=100", credential,
                        repository, "read the status of a deployment of " + repository)
                .stream()
                .map(node -> new DeploymentStatus(
                        node.path("state").asString(""),
                        Instant.parse(node.path("created_at").asString()),
                        text(node.path("environment_url"))))
                .toList();
    }

    /** One page, the newest first, which is all that is looked at; none where the right is missing. */
    private List<JsonNode> deploymentList(String path, Credential credential, String repository, String what) {
        var token = token(credential);
        var response = http.send("GET", path, token, null);
        if (response.status() == 403 && !GitHubHttp.rateLimited(response)) {
            notAllowedToReadDeployments(repository);
            return List.of();
        }
        if (!response.ok()) {
            throw http.failure(response, what, token);
        }
        var items = new ArrayList<JsonNode>();
        response.body().forEach(items::add);
        return items;
    }

    private static String text(JsonNode node) {
        var value = node.asString("");
        return value.isEmpty() ? null : value;
    }

    private void notAllowedToReadDeployments(String repository) {
        if (reported.add(repository + ":deployments")) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "The GitHub App has no permission to read the deployments of {0}: none are recorded from there. "
                            + "Give the App the permission Deployments read-only and accept it in the installation.",
                    repository);
        }
    }

    /** The end of the log of a job of Actions, or null if it cannot be read (it expired, or may not be read). */
    private String log(String repository, long job, LogSize size, String token) {
        var response = http.send("GET", "/repos/" + repository + "/actions/jobs/" + job + "/logs", token, null);
        if (response.status() == 302 || response.status() == 301) {
            var location = response.raw().headers().firstValue("location").orElse(null);
            var text = location == null ? null : http.getText(location);
            return text == null ? null : FeedbackText.tail(text, size);
        }
        if (response.status() == 403 && !GitHubHttp.rateLimited(response)) {
            missingPermission(response, repository, "actions");
            return null;
        }
        if (response.status() == 404 || response.status() == 410) {
            return null;
        }
        if (response.ok()) {
            return response.raw().body() == null ? null : FeedbackText.tail(response.raw().body(), size);
        }
        throw http.failure(response, "read the log of a check in " + repository, token);
    }

    /** A 403 that is no rate limit: reported once for the repository and the permission. */
    private boolean missingPermission(GitHubHttp.Response response, String repository, String permission) {
        if (response.status() != 403 || GitHubHttp.rateLimited(response)) {
            return false;
        }
        if (reported.add(repository + ":" + permission)) {
            LOG.log(
                    System.Logger.Level.WARNING,
                    "The GitHub App has no permission to read {0} of {1}: pull requests there are followed without "
                            + "them. Add the permission to the App and accept it in the installation.",
                    permission,
                    repository);
        }
        return true;
    }

    private GitHubHttp.Response get(String path, String token, String what) {
        var response = http.send("GET", path, token, null);
        if (!response.ok()) {
            throw http.failure(response, what, token);
        }
        return response;
    }

    /** Every item of a list that the platform serves in pages of 100, up to {@value #MAX_PAGES} pages. */
    private List<JsonNode> pages(String path, String token, String what) {
        var items = new ArrayList<JsonNode>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            var response = get(path + (path.contains("?") ? "&" : "?") + "per_page=100&page=" + page, token, what);
            var count = 0;
            for (var item : response.body()) {
                items.add(item);
                count++;
            }
            if (count < 100) {
                break;
            }
        }
        return items;
    }

    private static String login(JsonNode user) {
        return user.isMissingNode() || user.isNull() ? null : user.path("login").asString(null);
    }

    private PullRequest find(String repository, String branch, String state, String token) {
        for (var node : list(repository, branch, state, token)) {
            return pullRequest(node);
        }
        return null;
    }

    private Iterable<JsonNode> list(String repository, String branch, String state, String token) {
        var owner = repository.substring(0, repository.indexOf('/'));
        var head = URLEncoder.encode(owner + ":" + branch, StandardCharsets.UTF_8);
        var response = http.send(
                "GET", "/repos/" + repository + "/pulls?head=" + head + "&state=" + state + "&per_page=10", token, null);
        if (!response.ok()) {
            throw http.failure(response, "look for the pull request of " + branch + " in " + repository, token);
        }
        return response.body() == null ? java.util.List.of() : response.body();
    }

    private static PullRequest pullRequest(JsonNode node) {
        return new PullRequest(node.path("number").asInt(), node.path("html_url").asString());
    }

    private static String token(Credential credential) {
        return ((GitHubCredential) credential).token();
    }
}
