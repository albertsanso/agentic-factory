package dev.asf.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * GitHub for the end-to-end tests, as {@code FakeClaude} is Claude. It serves Git over HTTP through
 * {@code git http-backend} from bare repositories on disk, and the REST calls that delivery makes. It issues
 * installation tokens for the key of the App, checks one on every REST call and every push, and refuses a token
 * of another repository or an expired one. Every request is recorded.
 */
final class FakeGitHub implements AutoCloseable {

    /** What reached the fake, with the kind of credential it carried and never the credential. */
    record Request(String method, String path, String credential) {}

    private record Token(String repository, Instant expires, boolean reads) {}

    record PullRequest(int number, String head, String base, String title, String body, String state, String url) {}

    private final JsonMapper json = new JsonMapper();
    private final HttpServer server;
    private final Path root;
    private final PublicKey appKey;
    private final String appId;
    private final Map<String, Token> tokens = new ConcurrentHashMap<>();
    private final Map<String, List<PullRequest>> pullRequests = new ConcurrentHashMap<>();
    final List<Request> requests = new CopyOnWriteArrayList<>();
    /** Every token that was issued, to check that none is in a log. */
    final List<String> issued = new CopyOnWriteArrayList<>();
    private final AtomicInteger tokenCount = new AtomicInteger();

    /** What the next tokens are made for, instead of the repository asked for. Null for the right one. */
    volatile String issueForRepository;
    /** While set, a request to open a pull request waits for this, and is then dropped without an answer. */
    volatile java.util.concurrent.CountDownLatch holdRelease;
    /** Counted down when a request to open a pull request is held. */
    volatile java.util.concurrent.CountDownLatch holdReached;
    /**
     * While set, the next push of a branch is applied, and its answer waits for this, and is then dropped: the
     * caller does not know that the branch has changed.
     */
    volatile java.util.concurrent.CountDownLatch holdPushRelease;
    /** Counted down when a push is held. */
    volatile java.util.concurrent.CountDownLatch holdPushReached;
    /** Whether the next tokens are already expired. */
    volatile boolean issueExpired;
    /** Whether the installation has accepted the permissions to read checks, statuses and logs. */
    volatile boolean acceptReadPermissions = true;
    /** Whether the installation has accepted the permission to run builds again. */
    volatile boolean acceptRerunPermission = true;

    /** The requests to start a workflow, as path and body. */
    final List<String> dispatched = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** While set, a request to start a workflow is received and not answered. */
    volatile java.util.concurrent.CountDownLatch heldDispatch;
    /** While set, a build is run again and the answer is then held back and dropped: the caller does not know. */
    volatile java.util.concurrent.CountDownLatch holdRerunRelease;
    /** Counted down when the answer of a repetition is held. */
    volatile java.util.concurrent.CountDownLatch holdRerunReached;

    /**
     * While set, the second tag that is created from now on is created, and its answer waits for this, and is then
     * dropped: the caller does not know that the tag exists.
     */
    volatile java.util.concurrent.CountDownLatch holdTagRelease;
    /** Counted down when the answer of a tag is held. */
    volatile java.util.concurrent.CountDownLatch holdTagReached;
    private final AtomicInteger tagsCreated = new AtomicInteger();

    /** A comment on a commit. */
    record CommitComment(String repository, String commit, String body) {}

    final List<CommitComment> commitComments = new CopyOnWriteArrayList<>();
    /** The builds that were run again, by ID. */
    final List<Long> reruns = new CopyOnWriteArrayList<>();
    /** The tokens that can run builds again, and nothing else. */
    private final java.util.Set<String> rerunTokens = ConcurrentHashMap.newKeySet();
    /** The attempt of each build that was run more than once; a check of Actions is a build of its own here. */
    private final Map<Long, Integer> attempts = new ConcurrentHashMap<>();
    /** How a check ends when its build is run again; without one, as before. */
    private final Map<Long, String> whenRepeated = new ConcurrentHashMap<>();

    /** How many requests were answered with 304, because the caller had the answer already. */
    final AtomicInteger notModified = new AtomicInteger();

    /** A review of a pull request, as the platform lists it. */
    record Review(long id, String login, String state, String body, List<Comment> comments) {}

    record Comment(String path, int line, String body) {}

    /** A review that the factory posted. */
    record PostedReview(String repository, int number, String commit, String event, String body, List<Comment> comments) {}

    /** What a person wrote about a pull request of theirs; {@code headRepository} differs for a fork. */
    private record Authored(String author, String headRepository) {}

    final List<PostedReview> posted = new CopyOnWriteArrayList<>();
    private final Map<String, Authored> authored = new ConcurrentHashMap<>();
    /** While set, a review is recorded and its answer is then held back and dropped: the caller does not know. */
    volatile java.util.concurrent.CountDownLatch holdReviewRelease;
    /** Counted down when the answer of a review is held. */
    volatile java.util.concurrent.CountDownLatch holdReviewReached;

    /** A check run (or a status, with {@code app} not {@code github-actions}) of a commit. */
    record Check(long id, String name, String status, String conclusion, String summary, String log) {}

    private final Map<String, List<Review>> reviews = new ConcurrentHashMap<>();
    private final Map<String, List<Check>> checks = new ConcurrentHashMap<>();
    private final Map<String, java.util.Set<String>> writers = new ConcurrentHashMap<>();
    /** The account that merges pull requests on this platform. */
    static final String MERGER = "merger-gh";

    private final Map<String, String> merges = new ConcurrentHashMap<>();
    /** Who merged each, where that was not {@link #MERGER}: the factory's App. */
    private final Map<String, String> mergers = new ConcurrentHashMap<>();
    /** While set, no merge is done for an App, with this message, as a protected branch refuses it. */
    volatile String refuseMerges;
    /** While set, a merge is done and its answer is then held back and dropped: the caller does not know. */
    volatile java.util.concurrent.CountDownLatch holdMergeRelease;
    /** Counted down when the answer of a merge is held. */
    volatile java.util.concurrent.CountDownLatch holdMergeReached;
    private final Map<Long, String> logs = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger(1000);

    FakeGitHub(Path root, String appId, PublicKey appKey) throws IOException {
        this.root = Files.createDirectories(root);
        this.appId = appId;
        this.appKey = appKey;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** The bare repository {@code owner/name}. */
    Path repository(String repository) {
        return root.resolve(repository + ".git");
    }

    /** Makes the repository with the commit of the working directory as its {@code main}. */
    void create(String repository, Path work) throws Exception {
        var bare = Files.createDirectories(repository(repository));
        run(bare, "git", "init", "--bare", "-q", "-b", "main");
        run(bare, "git", "config", "http.receivepack", "true");
        // Pulling needs no credential, as for a public repository; pushing does.
        run(work, "git", "push", "-q", bare.toString(), "HEAD:refs/heads/main");
    }

    List<PullRequest> pullRequests(String repository) {
        return List.copyOf(pullRequests.getOrDefault(repository, List.of()));
    }

    /** The commit that the branch points to, or null. */
    String branch(String repository, String branch) throws Exception {
        var bare = repository(repository);
        var process = new ProcessBuilder("git", "rev-parse", "--verify", "-q", "refs/heads/" + branch)
                .directory(bare.toFile())
                .start();
        var out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        return process.waitFor() == 0 ? out : null;
    }

    /** The branches of the repository, by name. */
    List<String> branches(String repository) throws Exception {
        return run(repository(repository), "git", "for-each-ref", "--format=%(refname:short)").lines().sorted().toList();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var path = exchange.getRequestURI().getRawPath();
            var query = exchange.getRequestURI().getRawQuery();
            var body = exchange.getRequestBody().readAllBytes();
            var authorization = exchange.getRequestHeaders().getFirst("Authorization");
            requests.add(new Request(
                    exchange.getRequestMethod(),
                    path + (query == null ? "" : "?" + query),
                    kind(authorization)));
            if (path.matches("/[^/]+/[^/]+\\.git(/.*)?")) {
                git(exchange, path, query == null ? "" : query, body, authorization);
            } else {
                rest(exchange, path, query, body, authorization);
            }
        }
    }

    private static String kind(String authorization) {
        if (authorization == null) {
            return "none";
        }
        return authorization.startsWith("Bearer ") ? "bearer" : authorization.startsWith("Basic ") ? "basic" : "other";
    }

    // ---- Git over HTTP

    private void git(HttpExchange exchange, String path, String query, byte[] body, String authorization)
            throws IOException {
        var parts = path.substring(1).split("/", 3);
        var repository = parts[0] + "/" + parts[1].substring(0, parts[1].length() - ".git".length());
        var pushes = path.endsWith("/git-receive-pack") || query.contains("service=git-receive-pack");
        if (pushes) {
            var token = basicToken(authorization);
            var problem = check(token, repository);
            if (problem != null) {
                reply(exchange, 403, problem.getBytes(StandardCharsets.UTF_8), "text/plain");
                return;
            }
        }
        var builder = new ProcessBuilder("git", "http-backend").redirectErrorStream(false);
        var env = builder.environment();
        env.put("GIT_PROJECT_ROOT", root.toString());
        env.put("GIT_HTTP_EXPORT_ALL", "1");
        env.put("REQUEST_METHOD", exchange.getRequestMethod());
        env.put("PATH_INFO", URLDecoder.decode(path, StandardCharsets.UTF_8));
        env.put("QUERY_STRING", query);
        env.put("REMOTE_ADDR", "127.0.0.1");
        env.put("REMOTE_USER", "asf-app");
        env.put("CONTENT_LENGTH", "" + body.length);
        copy(exchange, "Content-Type", env, "CONTENT_TYPE");
        copy(exchange, "Content-Encoding", env, "HTTP_CONTENT_ENCODING");
        copy(exchange, "Git-Protocol", env, "GIT_PROTOCOL");
        var process = builder.start();
        var stderr = Thread.startVirtualThread(() -> {
            try {
                process.getErrorStream().readAllBytes();
            } catch (IOException _) {
                // Nothing to report.
            }
        });
        try (var in = process.getOutputStream()) {
            in.write(body);
        } catch (IOException _) {
            // The backend answered without reading it all.
        }
        var output = process.getInputStream().readAllBytes();
        try {
            process.waitFor();
            stderr.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        var heldPush = holdPushRelease;
        if (heldPush != null && exchange.getRequestMethod().equals("POST") && path.endsWith("/git-receive-pack")) {
            holdPushReached.countDown();
            try {
                heldPush.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Dropped on purpose");
        }
        var separator = indexOf(output, "\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        var status = 200;
        if (separator < 0) {
            reply(exchange, 500, output, "text/plain");
            return;
        }
        for (var line : new String(output, 0, separator, StandardCharsets.US_ASCII).split("\r\n")) {
            var colon = line.indexOf(':');
            var name = line.substring(0, colon);
            var value = line.substring(colon + 1).strip();
            if (name.equalsIgnoreCase("Status")) {
                status = Integer.parseInt(value.split(" ")[0]);
            } else {
                exchange.getResponseHeaders().add(name, value);
            }
        }
        var payload = new byte[output.length - separator - 4];
        System.arraycopy(output, separator + 4, payload, 0, payload.length);
        exchange.sendResponseHeaders(status, payload.length == 0 ? -1 : payload.length);
        if (payload.length > 0) {
            exchange.getResponseBody().write(payload);
        }
    }

    private static void copy(HttpExchange exchange, String header, Map<String, String> env, String variable) {
        var value = exchange.getRequestHeaders().getFirst(header);
        if (value != null) {
            env.put(variable, value);
        }
    }

    private static int indexOf(byte[] bytes, byte[] pattern) {
        outer:
        for (var i = 0; i + pattern.length <= bytes.length; i++) {
            for (var j = 0; j < pattern.length; j++) {
                if (bytes[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static String basicToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Basic ")) {
            return null;
        }
        var decoded = new String(Base64.getDecoder().decode(authorization.substring(6)), StandardCharsets.UTF_8);
        var colon = decoded.indexOf(':');
        return colon < 0 ? null : decoded.substring(colon + 1);
    }

    /** Null if the token may write to the repository now, else why not. */
    private String check(String token, String repository) {
        var known = token == null ? null : tokens.get(token);
        if (known == null) {
            return "Bad credentials";
        }
        if (!known.expires().isAfter(Instant.now())) {
            return "The token has expired";
        }
        if (!known.repository().equals(repository)) {
            return "The token is not for this repository";
        }
        return null;
    }

    // ---- REST

    final FakeIssues issues = new FakeIssues();
    /** The tokens that can read and write issues and do nothing else, with the repository of each. */
    private final Map<String, String> issueTokens = new java.util.concurrent.ConcurrentHashMap<>();

    /** Answers the calls about issues; false for any other call. */
    private boolean issues(HttpExchange exchange, String path, String query, byte[] body, String bearer)
            throws IOException {
        var method = exchange.getRequestMethod();
        var graphql = path.equals("/graphql") && method.equals("POST");
        var matches = path.matches("/repos/[^/]+/[^/]+/issues(/\\d+(/comments)?|/comments/\\d+)?");
        if (!graphql && !matches) {
            return false;
        }
        var owned = issueTokens.get(bearer);
        if (owned == null) {
            message(exchange, 403, "Resource not accessible by integration");
            return true;
        }
        FakeIssues.Answer answer;
        if (graphql) {
            answer = issues.graphql(json.readTree(body));
        } else {
            var segments = path.substring(1).split("/");
            var repository = segments[1] + "/" + segments[2];
            if (!repository.equals(owned)) {
                message(exchange, 404, "Not Found");
                return true;
            }
            if (segments.length == 4) {
                answer = issues.list(repository, param(query, "labels"));
            } else if (segments.length == 5 && !segments[4].equals("comments")) {
                answer = new FakeIssues.Answer(200, Map.of("locked", false));
            } else if (segments[4].equals("comments")) {
                answer = issues.edit(repository, Long.parseLong(segments[5]), json.readTree(body));
            } else if (method.equals("GET")) {
                answer = issues.comments(repository, Integer.parseInt(segments[4]));
            } else {
                answer = issues.post(repository, Integer.parseInt(segments[4]), json.readTree(body));
            }
        }
        send(exchange, answer.status(), answer.body());
        return true;
    }

    private void rest(HttpExchange exchange, String path, String query, byte[] body, String authorization)
            throws IOException {
        var method = exchange.getRequestMethod();
        var bearer = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7)
                : null;
        if (path.startsWith("/blob/") && method.equals("GET")) {
            // The signed address of a log: it takes no credential.
            var text = logs.get(Long.parseLong(path.substring("/blob/".length())));
            reply(exchange, text == null ? 404 : 200, text == null ? new byte[0] : text.getBytes(StandardCharsets.UTF_8), "text/plain");
            return;
        }
        if (bearer == null) {
            message(exchange, 401, "Requires authentication");
            return;
        }
        var isJwt = bearer.chars().filter(c -> c == '.').count() == 2;
        if (path.matches("/repos/[^/]+/[^/]+/installation") && method.equals("GET")) {
            if (!validJwt(bearer)) {
                message(exchange, 401, "A JSON web token could not be decoded");
                return;
            }
            send(exchange, 200, Map.of("id", 99));
            return;
        }
        if (path.equals("/app/installations/99/access_tokens") && method.equals("POST")) {
            if (!validJwt(bearer)) {
                message(exchange, 401, "A JSON web token could not be decoded");
                return;
            }
            var request = json.readTree(body);
            var repositories = request.path("repositories");
            var permissions = request.path("permissions");
            if (repositories.size() == 1 && permissions.size() == 1
                    && permissions.path("actions").asString().equals("write")) {
                if (!acceptRerunPermission) {
                    message(exchange, 422, "The permissions requested are not granted to this installation.");
                    return;
                }
                var token = "ghs_rerun" + tokenCount.incrementAndGet();
                rerunTokens.add(token);
                send(exchange, 201, Map.of("token", token, "expires_at", Instant.now().plusSeconds(3600).toString()));
                return;
            }
            if (repositories.size() == 1 && permissions.size() == 1
                    && permissions.path("issues").asString("").equals("write")) {
                var token = "ghs_issues" + tokenCount.incrementAndGet();
                issueTokens.put(token, "acme/" + repositories.get(0).asString());
                issued.add(token);
                send(exchange, 201, Map.of("token", token, "expires_at", Instant.now().plusSeconds(3600).toString()));
                return;
            }
            var reads = permissions.size() == 5
                    && permissions.path("checks").asString().equals("read")
                    && permissions.path("statuses").asString().equals("read")
                    && permissions.path("actions").asString().equals("read");
            // The token that reads deployments can do nothing else.
            var deploys = permissions.size() == 1 && permissions.path("deployments").asString("").equals("read");
            if (deploys && repositories.size() == 1) {
                var owned = "acme/" + repositories.get(0).asString();
                var deploymentToken = "ghs_" + UUID.randomUUID().toString().replace("-", "") + tokenCount.incrementAndGet();
                var until = Instant.now().plusSeconds(3600);
                tokens.put(deploymentToken, new Token(owned, until, false));
                issued.add(deploymentToken);
                send(exchange, 201, Map.of("token", deploymentToken, "expires_at", until.toString()));
                return;
            }
            if (repositories.size() != 1 || (permissions.size() != 2 && !reads)
                    || !permissions.path("contents").asString().equals("write")
                    || !permissions.path("pull_requests").asString().equals("write")) {
                message(exchange, 422, "The token must be for one repository with contents and pull_requests, "
                        + "and may read checks, statuses and actions");
                return;
            }
            if (reads && !acceptReadPermissions) {
                message(exchange, 422, "The permissions requested are not granted to this installation.");
                return;
            }
            // The owner is the one that the installation belongs to.
            var repository = issueForRepository != null ? issueForRepository : "acme/" + repositories.get(0).asString();
            var token = "ghs_" + UUID.randomUUID().toString().replace("-", "") + tokenCount.incrementAndGet();
            var expires = issueExpired ? Instant.now().minusSeconds(60) : Instant.now().plusSeconds(3600);
            tokens.put(token, new Token(repository, expires, reads));
            issued.add(token);
            send(exchange, 201, Map.of("token", token, "expires_at", expires.toString()));
            return;
        }
        if (path.equals("/app") && method.equals("GET")) {
            if (!validJwt(bearer)) {
                message(exchange, 401, "A JSON web token could not be decoded");
                return;
            }
            send(exchange, 200, Map.of("slug", "asf"));
            return;
        }
        if (isJwt) {
            message(exchange, 401, "Bad credentials");
            return;
        }
        if (issues(exchange, path, query, body, bearer)) {
            return;
        }
        var segments = path.substring(1).split("/");
        if (segments.length < 3 || !segments[0].equals("repos")) {
            message(exchange, 404, "Not Found");
            return;
        }
        var repository = segments[1] + "/" + segments[2];
        if (path.matches("/repos/[^/]+/[^/]+/actions/runs/\\d+/rerun-failed-jobs") && method.equals("POST")) {
            rerun(exchange, repository, Long.parseLong(segments[5]), bearer);
            return;
        }
        if (path.matches("/repos/[^/]+/[^/]+/actions/workflows/[^/]+/dispatches") && method.equals("POST")) {
            // Only with the token that may write to Actions and nothing else.
            if (!rerunTokens.contains(bearer)) {
                message(exchange, 403, "Resource not accessible by integration");
                return;
            }
            dispatched.add(path + " " + new String(body, StandardCharsets.UTF_8));
            var held = heldDispatch;
            if (held != null) {
                try {
                    held.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            reply(exchange, 204, new byte[0], "application/json");
            return;
        }
        var problem = check(bearer, repository);
        if (problem != null) {
            message(exchange, problem.equals("Bad credentials") ? 401 : 403, problem);
            return;
        }
        var rest = path.substring(("/repos/" + repository).length());
        if (rest.isEmpty() && method.equals("GET")) {
            send(exchange, 200, Map.of("default_branch", "main", "full_name", repository));
        } else if (rest.equals("/pulls") && method.equals("GET")) {
            var head = param(query, "head");
            var state = param(query, "state");
            var found = pullRequests.getOrDefault(repository, List.of()).stream()
                    .filter(pr -> head == null || (segments[1] + ":" + pr.head()).equals(head))
                    .filter(pr -> state == null || state.equals("all") || state.equals(pr.state()))
                    .map(FakeGitHub::view)
                    .toList();
            send(exchange, 200, found);
        } else if (rest.equals("/pulls") && method.equals("POST")) {
            open(exchange, repository, json.readTree(body));
        } else if (rest.matches("/pulls/\\d+") && method.equals("GET")) {
            pull(exchange, repository, Integer.parseInt(rest.substring("/pulls/".length())));
        } else if (rest.matches("/pulls/\\d+/commits") && method.equals("GET")) {
            commits(exchange, repository, Integer.parseInt(rest.split("/")[2]), query);
        } else if (rest.matches("/pulls/\\d+/reviews") && method.equals("GET")) {
            reviews(exchange, repository, Integer.parseInt(rest.split("/")[2]), query);
        } else if (rest.matches("/pulls/\\d+/reviews") && method.equals("POST")) {
            post(exchange, repository, Integer.parseInt(rest.split("/")[2]), json.readTree(body));
        } else if (rest.matches("/pulls/\\d+/reviews/\\d+/comments") && method.equals("GET")) {
            comments(exchange, repository, Integer.parseInt(rest.split("/")[2]), Long.parseLong(rest.split("/")[4]), query);
        } else if (rest.matches("/collaborators/[^/]+/permission") && method.equals("GET")) {
            var login = URLDecoder.decode(rest.split("/")[2], StandardCharsets.UTF_8);
            var writes = writers.getOrDefault(repository, java.util.Set.of()).contains(login);
            send(exchange, writes ? 200 : 404, writes ? Map.of("permission", "write") : Map.of("message", "Not Found"));
        } else if (rest.startsWith("/branches/") && method.equals("GET")) {
            var branch = URLDecoder.decode(rest.substring("/branches/".length()), StandardCharsets.UTF_8);
            var sha = branchQuietly(repository, branch);
            send(exchange, sha == null ? 404 : 200, sha == null ? Map.of("message", "Branch not found") : Map.of("name", branch, "commit", Map.of("sha", sha)));
        } else if (rest.startsWith("/compare/") && method.equals("GET")) {
            var range = URLDecoder.decode(rest.substring("/compare/".length()), StandardCharsets.UTF_8).split("\\.\\.\\.");
            try {
                var base = run(repository(repository), "git", "merge-base", range[0], range[1]).strip();
                var commits = new ArrayList<Map<String, Object>>();
                for (var sha : run(repository(repository), "git", "rev-list", "--reverse", range[0] + ".." + range[1])
                        .lines()
                        .toList()) {
                    commits.add(commitView(repository, sha));
                }
                var from = run(repository(repository), "git", "rev-parse", range[0]).strip();
                var status = !base.equals(from) ? "diverged" : commits.isEmpty() ? "identical" : "ahead";
                send(exchange, 200, Map.of(
                        "merge_base_commit", Map.of("sha", base), "status", status,
                        "total_commits", commits.size(), "commits", commits));
            } catch (Exception e) {
                message(exchange, 404, "Not Found");
            }
        } else if (rest.matches("/commits/[0-9a-f]+") && method.equals("GET")) {
            try {
                send(exchange, 200, commitView(repository, rest.split("/")[2]));
            } catch (Exception e) {
                message(exchange, 404, "Not Found");
            }
        } else if (rest.matches("/commits/[0-9a-f]+/pulls") && method.equals("GET")) {
            pullsOfCommit(exchange, repository, rest.split("/")[2]);
        } else if (rest.startsWith("/git/ref/tags/") && method.equals("GET")) {
            tagReference(exchange, repository, rest.substring("/git/ref/tags/".length()));
        } else if (rest.matches("/git/tags/[0-9a-f]+") && method.equals("GET")) {
            tagObject(exchange, repository, rest.substring("/git/tags/".length()));
        } else if (rest.equals("/git/tags") && method.equals("POST")) {
            createTagObject(exchange, repository, json.readTree(body));
        } else if (rest.equals("/git/refs") && method.equals("POST")) {
            createReference(exchange, repository, json.readTree(body));
        } else if (rest.equals("/deployments") && method.equals("GET")) {
            send(exchange, 200, deployments.getOrDefault(repository, List.of()).reversed().stream()
                    .map(one -> Map.of(
                            "id", one.id(), "sha", one.commit(), "environment", one.environment(),
                            "created_at", one.at().toString()))
                    .toList());
        } else if (rest.matches("/deployments/\\d+/statuses") && method.equals("GET")) {
            var id = Long.parseLong(rest.split("/")[2]);
            send(exchange, 200, deployments.getOrDefault(repository, List.of()).stream()
                    .filter(one -> one.id() == id)
                    .map(one -> Map.of(
                            "state", one.state(), "created_at", one.at().toString(),
                            "environment_url", url() + "/" + repository + "/environments/" + one.environment()))
                    .toList());
        } else if (rest.matches("/commits/[0-9a-f]+/comments") && method.equals("GET")) {
            var sha = rest.split("/")[2];
            send(exchange, 200, commitComments.stream()
                    .filter(c -> c.repository().equals(repository) && c.commit().equals(sha))
                    .map(c -> Map.of(
                            "user", Map.of("login", "asf[bot]"),
                            "body", c.body(),
                            "html_url", url() + "/" + repository + "/commit/" + c.commit()))
                    .toList());
        } else if (rest.matches("/commits/[0-9a-f]+/comments") && method.equals("POST")) {
            var sha = rest.split("/")[2];
            commitComments.add(new CommitComment(repository, sha, json.readTree(body).path("body").asString()));
            send(exchange, 201, Map.of("html_url", url() + "/" + repository + "/commit/" + sha));
        } else if (rest.matches("/commits/[0-9a-f]+/check-runs") && method.equals("GET")) {
            checkRuns(exchange, repository, rest.split("/")[2], bearer);
        } else if (rest.matches("/commits/[0-9a-f]+/status") && method.equals("GET")) {
            statuses(exchange, repository, rest.split("/")[2], bearer);
        } else if (rest.equals("/actions/runs") && method.equals("GET")) {
            builds(exchange, repository, param(query, "head_sha"), bearer);
        } else if (rest.matches("/actions/jobs/\\d+/logs") && method.equals("GET")) {
            var job = Long.parseLong(rest.split("/")[3]);
            if (!tokens.get(bearer).reads()) {
                message(exchange, 403, "Resource not accessible by integration");
            } else if (!logs.containsKey(job)) {
                message(exchange, 410, "Gone");
            } else {
                exchange.getResponseHeaders().set("Location", url() + "/blob/" + job);
                exchange.sendResponseHeaders(302, -1);
            }
        } else if (rest.matches("/pulls/\\d+/merge") && method.equals("PUT")) {
            mergeForTheApp(exchange, repository, Integer.parseInt(rest.split("/")[2]), json.readTree(body));
        } else if (rest.matches("/pulls/\\d+") && method.equals("PATCH")) {
            var number = Integer.parseInt(rest.substring("/pulls/".length()));
            close(exchange, repository, number, json.readTree(body));
        } else if (rest.startsWith("/git/refs/heads/") && method.equals("DELETE")) {
            var branch = URLDecoder.decode(rest.substring("/git/refs/heads/".length()), StandardCharsets.UTF_8);
            try {
                run(repository(repository), "git", "update-ref", "-d", "refs/heads/" + branch);
            } catch (Exception e) {
                message(exchange, 422, "Reference does not exist");
                return;
            }
            exchange.sendResponseHeaders(204, -1);
        } else {
            message(exchange, 404, "Not Found");
        }
    }

    private synchronized void open(HttpExchange exchange, String repository, JsonNode request) throws IOException {
        var release = holdRelease;
        if (release != null) {
            holdReached.countDown();
            try {
                release.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            // The caller is gone or has given up: the request ends without an answer, and opens nothing.
            throw new IOException("Dropped on purpose");
        }
        var head = request.path("head").asString();
        var list = pullRequests.computeIfAbsent(repository, _ -> new CopyOnWriteArrayList<>());
        if (list.stream().anyMatch(pr -> pr.head().equals(head) && pr.state().equals("open"))) {
            message(exchange, 422, "Validation Failed: A pull request already exists for " + head);
            return;
        }
        String commit;
        try {
            commit = branch(repository, head);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (commit == null) {
            message(exchange, 422, "Validation Failed: head is not a branch of the repository");
            return;
        }
        var pr = new PullRequest(
                list.size() + 1,
                head,
                request.path("base").asString(),
                request.path("title").asString(),
                request.path("body").asString(),
                "open",
                url() + "/" + repository + "/pull/" + (list.size() + 1));
        list.add(pr);
        send(exchange, 201, view(pr));
    }

    private synchronized void close(HttpExchange exchange, String repository, int number, JsonNode request)
            throws IOException {
        var list = pullRequests.getOrDefault(repository, new CopyOnWriteArrayList<>());
        for (var i = 0; i < list.size(); i++) {
            var pr = list.get(i);
            if (pr.number() == number) {
                var updated = new PullRequest(
                        pr.number(), pr.head(), pr.base(), pr.title(), pr.body(),
                        request.path("state").asString(pr.state()), pr.url());
                list.set(i, updated);
                send(exchange, 200, view(updated));
                return;
            }
        }
        message(exchange, 404, "Not Found");
    }

    private static HashMap<String, Object> view(PullRequest pr) {
        var view = new HashMap<String, Object>();
        view.put("number", pr.number());
        view.put("html_url", pr.url());
        view.put("state", pr.state());
        view.put("title", pr.title());
        return view;
    }

    private PullRequest pullRequest(String repository, int number) {
        return pullRequests.getOrDefault(repository, List.of()).stream()
                .filter(pr -> pr.number() == number)
                .findFirst()
                .orElse(null);
    }

    private void pull(HttpExchange exchange, String repository, int number) throws IOException {
        var pr = pullRequest(repository, number);
        if (pr == null) {
            message(exchange, 404, "Not Found");
            return;
        }
        var head = branchQuietly(repository, pr.head());
        var merged = merges.get(repository + "#" + number);
        var view = new HashMap<String, Object>();
        var written = authored.getOrDefault(repository + "#" + number, new Authored("asf[bot]", repository));
        view.put("number", number);
        view.put("html_url", pr.url());
        view.put("title", pr.title());
        view.put("body", pr.body());
        view.put("user", Map.of("login", written.author()));
        view.put("state", pr.state());
        view.put("merged", merged != null);
        view.put("merge_commit_sha", merged);
        // The account that merged, as the platform names it.
        view.put("merged_by", merged == null
                ? null
                : Map.of("login", mergers.getOrDefault(repository + "#" + number, MERGER)));
        view.put("head", Map.of(
                "sha", String.valueOf(head), "ref", pr.head(),
                "repo", Map.of("full_name", written.headRepository())));
        view.put("base", Map.of("ref", pr.base()));
        view.put("mergeable_state", merged != null || !pr.state().equals("open") ? "unknown" : mergeable(repository, pr));
        send(exchange, 200, view);
    }

    /** "dirty" when the head does not merge into the base branch, as the platform says it. */
    private String mergeable(String repository, PullRequest pr) {
        try {
            var process = new ProcessBuilder(
                            "git", "merge-tree", "--write-tree", "--name-only", pr.base(), "refs/heads/" + pr.head())
                    .directory(repository(repository).toFile())
                    .redirectErrorStream(true)
                    .start();
            process.getInputStream().readAllBytes();
            return process.waitFor() == 0 ? "clean" : "dirty";
        } catch (Exception e) {
            return "unknown";
        }
    }

    private void commits(HttpExchange exchange, String repository, int number, String query) throws IOException {
        var pr = pullRequest(repository, number);
        if (pr == null) {
            message(exchange, 404, "Not Found");
            return;
        }
        if (!"1".equals(param(query, "page")) && param(query, "page") != null) {
            send(exchange, 200, List.of());
            return;
        }
        try {
            var merged = merges.get(repository + "#" + number);
            // After a merge the platform still lists the commits that were merged.
            var range = merged == null ? pr.base() + "..refs/heads/" + pr.head() : merged + "^1.." + merged + "^2";
            var log = run(
                    repository(repository), "git", "log", "--reverse", "--format=%H%x09%an%x09%ae%x09%cn%x09%ce%x09%P",
                    range);
            var list = new ArrayList<Map<String, Object>>();
            for (var line : log.lines().filter(l -> !l.isBlank()).toList()) {
                var f = line.split("\t", -1);
                var entry = new HashMap<String, Object>();
                entry.put("sha", f[0]);
                entry.put("author", login(f[2]) == null ? null : Map.of("login", login(f[2])));
                entry.put("committer", login(f[4]) == null ? null : Map.of("login", login(f[4])));
                entry.put("commit", Map.of("author", Map.of("name", f[1]), "committer", Map.of("name", f[3])));
                entry.put("parents", java.util.Arrays.stream(f[5].split(" "))
                        .filter(parent -> !parent.isEmpty())
                        .map(parent -> Map.of("sha", parent))
                        .toList());
                list.add(entry);
            }
            send(exchange, 200, list);
        } catch (Exception e) {
            message(exchange, 404, "Not Found");
        }
    }

    /** People commit as {@code login@users.noreply.github.com}, which the platform links to the account. */
    private static String login(String email) {
        return email.endsWith("@users.noreply.github.com") && !email.startsWith("asf[bot]")
                ? email.substring(0, email.indexOf('@'))
                : null;
    }

    private void reviews(HttpExchange exchange, String repository, int number, String query) throws IOException {
        if (param(query, "page") != null && !"1".equals(param(query, "page"))) {
            send(exchange, 200, List.of());
            return;
        }
        var list = new ArrayList<Map<String, Object>>();
        for (var review : reviews.getOrDefault(repository + "#" + number, List.of())) {
            list.add(Map.of(
                    "id", review.id(), "user", Map.of("login", review.login()), "state", review.state(),
                    "body", review.body()));
        }
        send(exchange, 200, list);
    }

    private void post(HttpExchange exchange, String repository, int number, JsonNode request) throws IOException {
        var comments = new ArrayList<Comment>();
        request.path("comments").forEach(comment -> comments.add(new Comment(
                comment.path("path").asString(), comment.path("line").asInt(), comment.path("body").asString())));
        var id = (long) ids.incrementAndGet();
        var text = request.path("body").asString();
        posted.add(new PostedReview(
                repository, number, request.path("commit_id").asString(), request.path("event").asString(), text,
                comments));
        reviews.computeIfAbsent(repository + "#" + number, _ -> new CopyOnWriteArrayList<>())
                .add(new Review(id, "asf[bot]", "COMMENTED", text, comments));
        var held = holdReviewRelease;
        if (held != null) {
            holdReviewReached.countDown();
            try {
                held.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Dropped on purpose");
        }
        send(exchange, 200, Map.of("id", id, "html_url", url() + "/" + repository + "/pull/" + number + "#r" + id));
    }

    private void comments(HttpExchange exchange, String repository, int number, long id, String query)
            throws IOException {
        if (param(query, "page") != null && !"1".equals(param(query, "page"))) {
            send(exchange, 200, List.of());
            return;
        }
        var list = new ArrayList<Map<String, Object>>();
        reviews.getOrDefault(repository + "#" + number, List.of()).stream()
                .filter(review -> review.id() == id)
                .flatMap(review -> review.comments().stream())
                .forEach(comment -> list.add(Map.of("path", comment.path(), "line", comment.line(), "body", comment.body())));
        send(exchange, 200, list);
    }

    private void checkRuns(HttpExchange exchange, String repository, String commit, String bearer)
            throws IOException {
        if (!tokens.get(bearer).reads()) {
            message(exchange, 403, "Resource not accessible by integration");
            return;
        }
        var runs = new ArrayList<Map<String, Object>>();
        for (var check : checks.getOrDefault(repository + "@" + commit, List.of())) {
            if (check.id() < 0) {
                continue;
            }
            var run = new HashMap<String, Object>();
            run.put("id", check.id());
            run.put("name", check.name());
            run.put("status", check.status());
            run.put("conclusion", check.conclusion());
            run.put("app", Map.of("slug", "github-actions"));
            run.put("check_suite", Map.of("id", check.id()));
            run.put("html_url", url() + "/" + repository + "/runs/" + check.id());
            run.put("output", Map.of("title", "", "summary", check.summary() == null ? "" : check.summary()));
            runs.add(run);
        }
        send(exchange, 200, Map.of("total_count", runs.size(), "check_runs", runs));
    }

    private Map<String, Object> commitView(String repository, String sha) throws Exception {
        var fields = run(repository(repository), "git", "log", "-1", "--format=%H%x09%an%x09%ae%x09%P%x09%s", sha)
                .strip()
                .split("\t", 5);
        var view = new HashMap<String, Object>(Map.of(
                "sha", fields[0], "commit", Map.of("message", fields[4], "author", Map.of("name", fields[1]))));
        view.put("parents", java.util.Arrays.stream(fields[3].split(" "))
                .filter(parent -> !parent.isEmpty())
                .map(parent -> Map.of("sha", parent))
                .toList());
        // The account that GitHub links an address to.
        var suffix = "@users.noreply.github.com";
        if (fields[2].endsWith(suffix)) {
            view.put("author", Map.of("login", fields[2].substring(0, fields[2].length() - suffix.length())));
        }
        return view;
    }

    /** The merged pull request that {@code commit} merged, if it is one; none for a commit that was pushed directly. */
    private void pullsOfCommit(HttpExchange exchange, String repository, String commit) throws IOException {
        var found = pullRequests.getOrDefault(repository, List.of()).stream()
                .filter(pr -> commit.equals(merges.get(repository + "#" + pr.number())))
                .map(pr -> {
                    var view = view(pr);
                    view.put("merged_at", Instant.now().toString());
                    view.put("merge_commit_sha", commit);
                    view.put("base", Map.of("ref", pr.base()));
                    return view;
                })
                .toList();
        send(exchange, 200, found);
    }

    private void tagReference(HttpExchange exchange, String repository, String tag) throws IOException {
        try {
            var bare = repository(repository);
            var sha = run(bare, "git", "rev-parse", "--verify", "refs/tags/" + tag).strip();
            var type = run(bare, "git", "cat-file", "-t", sha).strip();
            send(exchange, 200, Map.of("ref", "refs/tags/" + tag, "object", Map.of("sha", sha, "type", type)));
        } catch (Exception e) {
            message(exchange, 404, "Not Found");
        }
    }

    private void tagObject(HttpExchange exchange, String repository, String sha) throws IOException {
        try {
            var lines = run(repository(repository), "git", "cat-file", "tag", sha).lines().toList();
            send(exchange, 200, Map.of("sha", sha, "object", Map.of(
                    "sha", lines.get(0).substring("object ".length()), "type", "commit")));
        } catch (Exception e) {
            message(exchange, 404, "Not Found");
        }
    }

    /** An annotated tag as Git stores it, which is no tag until a reference names it. */
    private void createTagObject(HttpExchange exchange, String repository, JsonNode request) throws IOException {
        try {
            var file = Files.createTempFile("asf-tag-", ".txt");
            try {
                Files.writeString(file, "object %s\ntype commit\ntag %s\ntagger asf[bot] <asf@users.noreply.github.com> %d +0000\n\n%s\n"
                        .formatted(
                                request.path("object").asString(), request.path("tag").asString(),
                                Instant.now().getEpochSecond(), request.path("message").asString().strip()));
                var sha = run(repository(repository), "git", "hash-object", "-t", "tag", "-w", file.toString()).strip();
                send(exchange, 201, Map.of("sha", sha));
            } finally {
                Files.delete(file);
            }
        } catch (Exception e) {
            message(exchange, 422, "Validation Failed");
        }
    }

    private void createReference(HttpExchange exchange, String repository, JsonNode request) throws IOException {
        try {
            // The empty old value makes Git refuse a reference that exists.
            run(repository(repository), "git", "update-ref", request.path("ref").asString(),
                    request.path("sha").asString(), "");
        } catch (Exception e) {
            message(exchange, 422, "Reference already exists");
            return;
        }
        var held = holdTagRelease;
        if (held != null && tagsCreated.incrementAndGet() == 2) {
            holdTagReached.countDown();
            try {
                held.await(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Dropped on purpose");
        }
        send(exchange, 201, Map.of("ref", request.path("ref").asString()));
    }

    private record Deployment(long id, String commit, String environment, String state, Instant at) {}

    private final Map<String, List<Deployment>> deployments = new ConcurrentHashMap<>();

    /** A deployment of a commit that ended in {@code state}, as a pipeline records it on the platform. */
    void deployment(String repository, String commit, String environment, String state) {
        deployments.computeIfAbsent(repository, _ -> new CopyOnWriteArrayList<>())
                .add(new Deployment(ids.incrementAndGet(), commit, environment, state, Instant.now()));
    }

    /** The names of the tags of a repository. */
    List<String> tags(String repository) throws Exception {
        return run(repository(repository), "git", "tag", "--list").lines().toList();
    }

    /** The commit that a tag names, and the message of its tag object. */
    String taggedCommit(String repository, String tag) throws Exception {
        return run(repository(repository), "git", "rev-list", "-n", "1", tag).strip();
    }

    String tagMessage(String repository, String tag) throws Exception {
        return run(repository(repository), "git", "tag", "--list", "--format=%(contents)", tag);
    }

    /** A new branch at the head of {@code from}, as a person starts their work. */
    void createBranch(String repository, String branch, String from) throws Exception {
        run(repository(repository), "git", "branch", branch, from);
    }

    private void builds(HttpExchange exchange, String repository, String commit, String bearer) throws IOException {
        if (!tokens.get(bearer).reads()) {
            message(exchange, 403, "Resource not accessible by integration");
            return;
        }
        var runs = checks.getOrDefault(repository + "@" + commit, List.of()).stream()
                .filter(check -> check.id() >= 0)
                .map(check -> Map.of(
                        "id", check.id(),
                        "check_suite_id", check.id(),
                        "run_attempt", attempts.getOrDefault(check.id(), 1),
                        "status", check.status()))
                .toList();
        send(exchange, 200, Map.of("total_count", runs.size(), "workflow_runs", runs));
    }

    private void rerun(HttpExchange exchange, String repository, long build, String bearer) throws IOException {
        if (!rerunTokens.contains(bearer)) {
            message(exchange, 403, "Resource not accessible by integration");
            return;
        }
        for (var entry : checks.entrySet()) {
            var list = entry.getValue();
            for (int i = 0; i < list.size() && entry.getKey().startsWith(repository + "@"); i++) {
                var check = list.get(i);
                if (check.id() != build) {
                    continue;
                }
                reruns.add(build);
                attempts.merge(build, 2, (now, _) -> now + 1);
                list.set(i, new Check(
                        check.id(), check.name(), "completed",
                        whenRepeated.getOrDefault(build, check.conclusion()), check.summary(), check.log()));
                var held = holdRerunRelease;
                if (held != null) {
                    holdRerunReached.countDown();
                    try {
                        held.await(60, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    throw new IOException("Dropped on purpose");
                }
                send(exchange, 201, Map.of());
                return;
            }
        }
        message(exchange, 404, "Not Found");
    }

    private void statuses(HttpExchange exchange, String repository, String commit, String bearer) throws IOException {
        if (!tokens.get(bearer).reads()) {
            message(exchange, 403, "Resource not accessible by integration");
            return;
        }
        var list = new ArrayList<Map<String, Object>>();
        for (var check : checks.getOrDefault(repository + "@" + commit, List.of())) {
            if (check.id() >= 0) {
                continue;
            }
            list.add(Map.of(
                    "context", check.name(), "state", check.conclusion(),
                    "description", check.summary() == null ? "" : check.summary()));
        }
        send(exchange, 200, Map.of("state", "pending", "statuses", list));
    }

    private String branchQuietly(String repository, String branch) {
        try {
            return branch(repository, branch);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- What people and machines do on the platform, for tests

    /** A branch of a person, at the head of {@code main}. */
    void createBranch(String repository, String branch) throws Exception {
        run(repository(repository), "git", "branch", branch, "main");
    }

    /**
     * A pull request that a person opens from {@code branch} into {@code main}; with a {@code headRepository} other
     * than {@code repository}, as if it came from a fork. Returns its number.
     */
    synchronized int openByPerson(
            String repository, String branch, String title, String body, String author, String headRepository) {
        var list = pullRequests.computeIfAbsent(repository, _ -> new CopyOnWriteArrayList<>());
        var number = list.size() + 1;
        list.add(new PullRequest(
                number, branch, "main", title, body, "open", url() + "/" + repository + "/pull/" + number));
        authored.put(repository + "#" + number, new Authored(author, headRepository));
        return number;
    }

    /** Someone with this login may write to the repository. */
    void writer(String repository, String login) {
        writers.computeIfAbsent(repository, _ -> ConcurrentHashMap.newKeySet()).add(login);
    }

    /** A review of a pull request; the ID is returned. */
    long review(String repository, int number, String login, String state, String body, Comment... comments) {
        var id = (long) ids.incrementAndGet();
        reviews.computeIfAbsent(repository + "#" + number, _ -> new CopyOnWriteArrayList<>())
                .add(new Review(id, login, state, body, List.of(comments)));
        return id;
    }

    /** A check run of Actions on a commit, with the log of its job. */
    void checkRun(String repository, String commit, String name, String conclusion, String summary, String log) {
        var id = (long) ids.incrementAndGet();
        if (log != null) {
            logs.put(id, log);
        }
        checks.computeIfAbsent(repository + "@" + commit, _ -> new CopyOnWriteArrayList<>())
                .add(new Check(id, name, "completed", conclusion, summary, log));
    }

    /** A check run of Actions that fails now and passes when its build is run again. */
    void flakyCheck(String repository, String commit, String name, String log) {
        checkRun(repository, commit, name, "failure", "", log);
        var list = checks.get(repository + "@" + commit);
        whenRepeated.put(list.get(list.size() - 1).id(), "success");
    }

    /** A run that has not finished. */
    void runningCheck(String repository, String commit, String name) {
        checks.computeIfAbsent(repository + "@" + commit, _ -> new CopyOnWriteArrayList<>())
                .add(new Check(ids.incrementAndGet(), name, "in_progress", null, null, null));
    }

    /** The App merges at the head that it names, and only there. */
    private void mergeForTheApp(HttpExchange exchange, String repository, int number, JsonNode request)
            throws IOException {
        var refusal = refuseMerges;
        var pr = pullRequest(repository, number);
        if (pr == null || !pr.state().equals("open")) {
            message(exchange, 405, "Pull Request is not mergeable");
            return;
        }
        if (refusal != null) {
            message(exchange, 405, refusal);
            return;
        }
        if (!request.path("sha").asString("").equals(branchQuietly(repository, pr.head()))) {
            message(exchange, 409, "Head branch was modified. Review and try the merge again.");
            return;
        }
        String commit;
        try {
            synchronized (this) {
                mergers.put(repository + "#" + number, "asf[bot]");
                merge(repository, number);
                commit = merges.get(repository + "#" + number);
            }
        } catch (Exception e) {
            message(exchange, 405, "Pull Request is not mergeable");
            return;
        }
        var release = holdMergeRelease;
        if (release != null) {
            holdMergeReached.countDown();
            try {
                release.await(120, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Dropped on purpose");
        }
        send(exchange, 200, Map.of("sha", commit, "merged", true, "message", "Pull Request successfully merged"));
    }

    /** Merges the pull request into its base branch, as a person does it on the platform. */
    synchronized void merge(String repository, int number) throws Exception {
        var pr = pullRequest(repository, number);
        var bare = repository(repository);
        var head = "refs/heads/" + pr.head();
        var tree = run(bare, "git", "merge-tree", "--write-tree", pr.base(), head).lines().findFirst().orElseThrow();
        var commit = run(
                        bare, "git", "-c", "user.name=Merger", "-c", "user.email=merger@users.noreply.github.com",
                        "commit-tree", tree, "-p", pr.base(), "-p", head, "-m", "Merge pull request #" + number)
                .strip();
        run(bare, "git", "update-ref", "refs/heads/" + pr.base(), commit);
        merges.put(repository + "#" + number, commit);
        setState(repository, number, "closed");
    }

    /** Merges {@code base} into the branch, as the button "Update branch" does for {@code login}. */
    synchronized void updateBranch(String repository, String branch, String base, String login) throws Exception {
        var bare = repository(repository);
        var head = "refs/heads/" + branch;
        var tree = run(bare, "git", "merge-tree", "--write-tree", head, base).lines().findFirst().orElseThrow();
        var commit = run(
                        bare, "git", "-c", "user.name=" + login,
                        "-c", "user.email=" + login + "@users.noreply.github.com",
                        "commit-tree", tree, "-p", head, "-p", base, "-m", "Merge " + base + " into " + branch)
                .strip();
        run(bare, "git", "update-ref", head, commit);
    }

    /** Closes the pull request without merging it, as a person does. */
    synchronized void closePullRequest(String repository, int number) {
        setState(repository, number, "closed");
    }

    private void setState(String repository, int number, String state) {
        var list = pullRequests.get(repository);
        for (var i = 0; i < list.size(); i++) {
            var pr = list.get(i);
            if (pr.number() == number) {
                list.set(i, new PullRequest(pr.number(), pr.head(), pr.base(), pr.title(), pr.body(), state, pr.url()));
            }
        }
    }

    /**
     * The base branch gets a commit that changes {@code file} to {@code moved}, which conflicts with the branch, and
     * {@code login} merges it into the branch with {@code resolution} as the content of the file. Both appear at
     * once, so that nobody sees a pull request with a conflict.
     */
    synchronized void resolveConflict(
            String repository, String branch, String base, String file, String moved, String resolution, String login)
            throws Exception {
        var work = Files.createTempDirectory("asf-person-");
        try {
            run(work, "git", "clone", "-q", "--branch", base, repository(repository).toString(), work.toString());
            for (var setting : List.of("user.name=" + login, "user.email=" + login + "@users.noreply.github.com")) {
                run(work, "git", "config", setting.split("=")[0], setting.split("=")[1]);
            }
            Files.writeString(work.resolve(file), moved);
            run(work, "git", "commit", "-q", "-a", "-m", "The base branch moves");
            run(work, "git", "checkout", "-q", branch);
            var merge = new ProcessBuilder("git", "merge", "--no-commit", base)
                    .directory(work.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (merge.waitFor() != 1) {
                throw new IllegalStateException("The merge of " + base + " into " + branch + " has no conflict");
            }
            Files.writeString(work.resolve(file), resolution);
            run(work, "git", "commit", "-q", "-a", "-m", "Merge " + base + " into " + branch);
            run(work, "git", "push", "-q", "--atomic", "origin", base, branch);
        } finally {
            try (var files = Files.walk(work)) {
                files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    /** Commits a file to a branch, as {@code login} does, through a clone. Returns the new commit. */
    String commit(String repository, String branch, String file, String content, String login) throws Exception {
        return commit(repository, branch, file, content.getBytes(StandardCharsets.UTF_8), login);
    }

    String commit(String repository, String branch, String file, byte[] content, String login) throws Exception {
        var work = Files.createTempDirectory("asf-person-");
        try {
            run(work, "git", "clone", "-q", "--branch", branch, repository(repository).toString(), work.toString());
            Files.createDirectories(work.resolve(file).getParent() == null ? work : work.resolve(file).getParent());
            Files.write(work.resolve(file), content);
            run(work, "git", "add", "--all");
            run(work, "git", "-c", "user.name=" + login, "-c", "user.email=" + login + "@users.noreply.github.com",
                    "commit", "-q", "-m", "A change by " + login);
            run(work, "git", "push", "-q", "origin", "HEAD:refs/heads/" + branch);
            return run(work, "git", "rev-parse", "HEAD").strip();
        } finally {
            try (var files = Files.walk(work)) {
                files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    private boolean validJwt(String jwt) {
        var parts = jwt.split("\\.");
        if (parts.length != 3) {
            return false;
        }
        try {
            var signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(appKey);
            signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(Base64.getUrlDecoder().decode(parts[2]))) {
                return false;
            }
            var claims = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
            var exp = claims.path("exp").asLong();
            var iat = claims.path("iat").asLong();
            var now = Instant.now().getEpochSecond();
            return claims.path("iss").asString().equals(appId) && exp > now && exp - now <= 600 && iat <= now;
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    private static String param(String query, String name) {
        if (query == null) {
            return null;
        }
        for (var pair : query.split("&")) {
            var eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(name)) {
                return URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private void message(HttpExchange exchange, int status, String message) throws IOException {
        send(exchange, status, Map.of("message", message));
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        var bytes = json.writeValueAsBytes(body);
        if (status == 200 && exchange.getRequestMethod().equals("GET")) {
            var etag = "\"" + Integer.toHexString(java.util.Arrays.hashCode(bytes)) + "\"";
            exchange.getResponseHeaders().set("ETag", etag);
            if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                notModified.incrementAndGet();
                exchange.sendResponseHeaders(304, -1);
                return;
            }
        }
        reply(exchange, status, bytes, "application/json");
    }

    private static void reply(HttpExchange exchange, int status, byte[] body, String type) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
    }

    private static String run(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var out = new ByteArrayOutputStream();
        process.getInputStream().transferTo(out);
        if (process.waitFor() != 0) {
            throw new IllegalStateException(String.join(" ", command) + ": " + out.toString(StandardCharsets.UTF_8));
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /** For tests: the tokens that are valid now. */
    List<String> validTokens() {
        var valid = new ArrayList<String>();
        tokens.forEach((token, known) -> {
            if (known.expires().isAfter(Instant.now())) {
                valid.add(token);
            }
        });
        return valid;
    }
}
