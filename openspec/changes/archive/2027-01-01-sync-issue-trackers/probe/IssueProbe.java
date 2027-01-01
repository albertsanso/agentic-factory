import dev.asf.platform.github.GitHubApp;
import dev.asf.platform.github.GitHubHttp;
import dev.asf.platform.github.PemKeys;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/** Throwaway program of task 1.1: what a token with issues:write alone sees of an issue. See run.sh. */
public class IssueProbe {

    static final String QUERY = """
            query($owner: String!, $name: String!, $number: Int!) {
              repository(owner: $owner, name: $name) {
                issue(number: $number) {
                  number title body state locked lastEditedAt
                  author { login }
                  timelineItems(last: 50, itemTypes: [LABELED_EVENT, UNLABELED_EVENT, RENAMED_TITLE_EVENT]) {
                    nodes {
                      __typename
                      ... on LabeledEvent { id createdAt label { name }
                        actor { login ... on User { databaseId } ... on Bot { databaseId } } }
                      ... on UnlabeledEvent { id createdAt label { name } actor { login } }
                      ... on RenamedTitleEvent { id createdAt previousTitle currentTitle actor { login } }
                    }
                  }
                  comments(first: 50) {
                    nodes {
                      databaseId body createdAt lastEditedAt editor { login }
                      author { login ... on User { databaseId } ... on Bot { databaseId } }
                    }
                  }
                }
              }
            }
            """;

    static GitHubHttp http;
    static String token;
    static String owner;
    static String name;
    static final JsonMapper JSON = JsonMapper.builder().build();

    public static void main(String[] args) throws Exception {
        var repository = System.getenv("REPOSITORY");
        owner = repository.split("/")[0];
        name = repository.split("/")[1];
        var apiUrl = System.getenv().getOrDefault("ASF_GITHUB_API_URL", "https://api.github.com");
        http = new GitHubHttp(apiUrl, HttpClient.newHttpClient(), JSON, Duration.ofSeconds(30), "asf-issue-probe");
        var key = PemKeys.privateKey(Files.readString(Path.of(System.getenv("APP_KEY_FILE"))));
        var app = new GitHubApp(System.getenv("APP_ID"), key, http, JSON, Clock.systemUTC());
        token = app.issueToken(repository)
                .orElseThrow(() -> new IllegalStateException("The installation did not accept issues:write"))
                .value();

        // With arguments, one step at a time, for whoever makes the changes some other way.
        if (args.length > 0) {
            step(repository, args);
            return;
        }

        var number = Integer.parseInt(ask("Number of an open issue with a description"));
        show("as it is", number);
        pause("Edit its DESCRIPTION");
        show("after the description changed", number);
        pause("Edit its TITLE only");
        show("after the title changed", number);
        pause("Add a label, remove it and add it again");
        show("after labels changed", number);

        var posted = http.send("POST", "/repos/" + repository + "/issues/" + number + "/comments", token,
                Map.of("body", "<!-- probe -->\nposted by the probe"));
        System.out.println("posting a comment: HTTP " + posted.status());
        var id = posted.body().path("id").asLong();
        var changed = http.send("PATCH", "/repos/" + repository + "/issues/comments/" + id, token,
                Map.of("body", "<!-- probe -->\nchanged by the probe"));
        System.out.println("changing it: HTTP " + changed.status());

        pause("Write two comments; edit one yourself and let SOMEBODY ELSE edit the other");
        show("after comments", number);

        for (var kind : new String[] {"transferred", "locked", "deleted"}) {
            var answer = ask("Number of a " + kind + " issue (empty to skip)");
            if (!answer.isBlank()) {
                var gone = Integer.parseInt(answer);
                show(kind, gone);
                var rest = http.send("GET", "/repos/" + repository + "/issues/" + gone, token, null);
                System.out.println("REST read: HTTP " + rest.status());
                var comment = http.send("POST", "/repos/" + repository + "/issues/" + gone + "/comments", token,
                        Map.of("body", "probe"));
                System.out.println("REST comment: HTTP " + comment.status() + " " + comment.body());
            }
        }
    }

    static void step(String repository, String[] args) {
        var id = args[1];
        switch (args[0]) {
            case "show" -> show("issue " + id, Integer.parseInt(id));
            case "post" -> print("POST comment", http.send("POST",
                    "/repos/" + repository + "/issues/" + id + "/comments", token,
                    Map.of("body", "<!-- probe -->\nposted by the probe")));
            case "patch" -> print("PATCH comment", http.send("PATCH",
                    "/repos/" + repository + "/issues/comments/" + id, token,
                    Map.of("body", "<!-- probe -->\nchanged by the probe")));
            case "rest" -> print("GET issue", http.send("GET", "/repos/" + repository + "/issues/" + id, token, null));
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    static void print(String what, GitHubHttp.Response response) {
        var body = response.body();
        System.out.println(what + ": HTTP " + response.status() + " "
                + (body == null ? "" : "id=" + body.path("id") + " locked=" + body.path("locked") + " message="
                        + body.path("message")));
    }

    static void show(String what, int number) {
        System.out.println("===== " + what + " =====");
        try {
            var data = http.graphql(token, QUERY, Map.of("owner", owner, "name", name, "number", number), "read");
            System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(data));
        } catch (RuntimeException failed) {
            System.out.println(failed);
        }
    }

    static void pause(String action) {
        ask(action + ", then press Enter");
    }

    static String ask(String question) {
        System.out.print(question + ": ");
        return System.console().readLine().strip();
    }
}
