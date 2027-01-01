package dev.asf.changedelivery.github;

import dev.asf.platform.github.GitHubHttp;

/** The calls of {@link GitHubHttp}, with its failures as those of delivery. */
final class DeliveryHttp {

    private final GitHubHttp http;

    DeliveryHttp(GitHubHttp http) {
        this.http = http;
    }

    GitHubHttp.Response send(String method, String path, String bearer, Object body) {
        return Translation.of(() -> http.send(method, path, bearer, body));
    }

    RuntimeException failure(GitHubHttp.Response response, String what, String token) {
        return Translation.of(http.failure(response, what, token));
    }

    String getText(String url) {
        return Translation.of(() -> http.getText(url));
    }
}
