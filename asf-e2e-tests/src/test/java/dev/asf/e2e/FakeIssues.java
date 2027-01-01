package dev.asf.e2e;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import tools.jackson.databind.JsonNode;

/** The issues of {@link FakeGitHub}: labels, edits and comments, as REST and GraphQL show them. */
final class FakeIssues {

    /** The account under which the App comments: {@code asf[bot]} over REST, {@code asf} over GraphQL. */
    private static final String APP = "asf";

    record Account(String login, long id) {}

    record Comment(long id, Account author, String body, Instant editedAt) {}

    private static final class Issue {
        final int number;
        String title;
        String body;
        String state = "OPEN";
        Instant editedAt;
        Instant updatedAt = Instant.now();
        final List<String> labels = new ArrayList<>();
        final List<Map<String, Object>> events = new ArrayList<>();
        final List<Comment> comments = new ArrayList<>();

        Issue(int number, String title, String body) {
            this.number = number;
            this.title = title;
            this.body = body;
        }
    }

    /** The answer to a request: a status and what to send. */
    record Answer(int status, Object body) {}

    private final Map<String, Map<Integer, Issue>> repositories = new LinkedHashMap<>();
    private long nextComment = 1_000;
    private int nextEvent;
    private int lists;
    /** While set, every request about issues is answered with this failure. */
    volatile boolean failing;
    /** While set, the answer to a new comment is held back, after the comment is there. */
    volatile CountDownLatch holdRelease;
    volatile CountDownLatch holdReached;

    synchronized void open(String repository, int number, String title, String body) {
        repositories.computeIfAbsent(repository, _ -> new LinkedHashMap<>()).put(number, new Issue(number, title, body));
    }

    synchronized void label(String repository, int number, String label, Account by) {
        var issue = issue(repository, number);
        issue.labels.add(label);
        var now = Instant.now();
        issue.events.add(Map.of(
                "__typename", "LabeledEvent",
                "id", "LE_" + repository + "_" + number + "_" + ++nextEvent,
                "createdAt", now.toString(),
                "label", Map.of("name", label),
                "actor", Map.of("login", by.login(), "databaseId", by.id())));
        issue.updatedAt = now;
    }

    /** Sets the label and changes the description right after it, before anybody can have seen either. */
    synchronized void labelAndEdit(String repository, int number, String label, Account by, String newBody) {
        label(repository, number, label, by);
        var issue = issue(repository, number);
        issue.body = newBody;
        issue.editedAt = Instant.now().plusMillis(1);
        issue.updatedAt = issue.editedAt;
    }

    synchronized void comment(String repository, int number, Account author, String body) {
        var issue = issue(repository, number);
        issue.comments.add(new Comment(++nextComment, author, body, null));
        issue.updatedAt = Instant.now();
    }

    /** The comments of the App in an issue, without their markers. */
    synchronized List<String> own(String repository, int number) {
        return issue(repository, number).comments.stream()
                .filter(comment -> comment.author().login().equals(APP))
                .map(comment -> comment.body().substring(comment.body().indexOf('\n') + 1))
                .toList();
    }

    /** How often the list of labelled issues was asked for. */
    synchronized int lists() {
        return lists;
    }

    private Issue issue(String repository, int number) {
        return repositories.get(repository).get(number);
    }

    synchronized Answer list(String repository, String label) {
        lists++;
        if (failing) {
            return new Answer(502, Map.of());
        }
        return new Answer(200, repositories.getOrDefault(repository, Map.of()).values().stream()
                .filter(issue -> issue.state.equals("OPEN") && issue.labels.contains(label))
                .map(issue -> Map.of("number", issue.number, "updated_at", issue.updatedAt.toString()))
                .toList());
    }

    synchronized Answer comments(String repository, int number) {
        if (failing) {
            return new Answer(502, Map.of());
        }
        return new Answer(200, issue(repository, number).comments.stream()
                .map(comment -> Map.of(
                        "id", comment.id(),
                        "body", comment.body(),
                        "user", Map.of("login", comment.author().login().equals(APP)
                                ? APP + "[bot]"
                                : comment.author().login())))
                .toList());
    }

    Answer post(String repository, int number, JsonNode request) {
        Answer answer;
        synchronized (this) {
            if (failing) {
                return new Answer(502, Map.of());
            }
            comment(repository, number, new Account(APP, 9), request.path("body").asString());
            answer = new Answer(201, Map.of("id", nextComment));
        }
        var release = holdRelease;
        if (release != null) {
            holdReached.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return answer;
    }

    synchronized Answer edit(String repository, long id, JsonNode request) {
        if (failing) {
            return new Answer(502, Map.of());
        }
        for (var issue : repositories.getOrDefault(repository, Map.of()).values()) {
            for (var i = 0; i < issue.comments.size(); i++) {
                var comment = issue.comments.get(i);
                if (comment.id() == id) {
                    issue.comments.set(
                            i, new Comment(id, comment.author(), request.path("body").asString(), Instant.now()));
                    return new Answer(200, Map.of("id", id));
                }
            }
        }
        return new Answer(404, Map.of());
    }

    synchronized Answer graphql(JsonNode request) {
        if (failing) {
            return new Answer(502, Map.of());
        }
        var variables = request.path("variables");
        var repository = variables.path("owner").asString() + "/" + variables.path("name").asString();
        var issue = issue(repository, variables.path("number").asInt());
        var shown = new LinkedHashMap<String, Object>();
        if (request.path("query").asString().contains("comments(last")) {
            shown.put("comments", Map.of("nodes", issue.comments.stream()
                    .map(comment -> {
                        var node = new LinkedHashMap<String, Object>();
                        node.put("databaseId", comment.id());
                        node.put("body", comment.body());
                        node.put("lastEditedAt", comment.editedAt() == null ? null : comment.editedAt().toString());
                        node.put("author", Map.of(
                                "login", comment.author().login(), "databaseId", comment.author().id()));
                        return node;
                    })
                    .toList()));
        } else {
            shown.put("url", "https://github.com/" + repository + "/issues/" + issue.number);
            shown.put("title", issue.title);
            shown.put("body", issue.body);
            shown.put("state", issue.state);
            shown.put("lastEditedAt", issue.editedAt == null ? null : issue.editedAt.toString());
            shown.put("labels", Map.of("nodes", issue.labels.stream().map(name -> Map.of("name", name)).toList()));
            shown.put("timelineItems", Map.of("nodes", List.copyOf(issue.events)));
        }
        return new Answer(200, Map.of("data", Map.of("repository", Map.of("issue", shown))));
    }
}
