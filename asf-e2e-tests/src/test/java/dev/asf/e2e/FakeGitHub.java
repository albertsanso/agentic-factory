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

    private record Token(String repository, Instant expires) {}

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
    /** Whether the next tokens are already expired. */
    volatile boolean issueExpired;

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

    private void rest(HttpExchange exchange, String path, String query, byte[] body, String authorization)
            throws IOException {
        var method = exchange.getRequestMethod();
        var bearer = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7)
                : null;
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
            if (repositories.size() != 1 || permissions.size() != 2
                    || !permissions.path("contents").asString().equals("write")
                    || !permissions.path("pull_requests").asString().equals("write")) {
                message(exchange, 422, "The token must be for one repository with contents and pull_requests");
                return;
            }
            // The owner is the one that the installation belongs to.
            var repository = issueForRepository != null ? issueForRepository : "acme/" + repositories.get(0).asString();
            var token = "ghs_" + UUID.randomUUID().toString().replace("-", "") + tokenCount.incrementAndGet();
            var expires = issueExpired ? Instant.now().minusSeconds(60) : Instant.now().plusSeconds(3600);
            tokens.put(token, new Token(repository, expires));
            issued.add(token);
            send(exchange, 201, Map.of("token", token, "expires_at", expires.toString()));
            return;
        }
        if (isJwt) {
            message(exchange, 401, "Bad credentials");
            return;
        }
        var segments = path.substring(1).split("/");
        if (segments.length < 3 || !segments[0].equals("repos")) {
            message(exchange, 404, "Not Found");
            return;
        }
        var repository = segments[1] + "/" + segments[2];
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

    private static Map<String, Object> view(PullRequest pr) {
        var view = new HashMap<String, Object>();
        view.put("number", pr.number());
        view.put("html_url", pr.url());
        view.put("state", pr.state());
        view.put("title", pr.title());
        return view;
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
        reply(exchange, status, json.writeValueAsBytes(body), "application/json");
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
