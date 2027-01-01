package dev.asf.changedelivery.github;

import dev.asf.platform.github.GitHubApp;
import dev.asf.platform.github.InstallationToken;
import java.util.Map;
import java.util.Optional;

/** The rights that change delivery asks the App for, and its failures as those of delivery. */
final class DeliveryApp {

    /** What a token can do to deliver: write the branch and the pull request. */
    static final Map<String, String> DELIVERY_PERMISSIONS = Map.of("contents", "write", "pull_requests", "write");

    /**
     * The only rights that a token gets: those of delivery, and reading what follows a pull request: its checks,
     * their commit statuses and the logs of Actions.
     */
    static final Map<String, String> PERMISSIONS = Map.of(
            "contents", "write",
            "pull_requests", "write",
            "checks", "read",
            "statuses", "read",
            "actions", "read");

    /** The one right of the token that runs a build again. It is asked for alone, and used for nothing else. */
    static final Map<String, String> RERUN_PERMISSIONS = Map.of("actions", "write");

    /** The one right of the token that reads deployments, asked for alone for the same reason. */
    static final Map<String, String> DEPLOYMENT_PERMISSIONS = Map.of("deployments", "read");

    private final GitHubApp app;

    DeliveryApp(GitHubApp app) {
        this.app = app;
    }

    String botLogin() {
        return Translation.of(app::botLogin);
    }

    /** A credential for {@code repository} ({@code owner/name}) alone. */
    GitHubCredential installationToken(String repository) {
        // An installation may not have accepted the rights to read checks: delivery needs no more than its own.
        return Translation.of(() -> credential(app.token(repository, PERMISSIONS, DELIVERY_PERMISSIONS)));
    }

    /** A credential that can only run builds again, or empty if the installation did not accept that right. */
    Optional<GitHubCredential> rerunToken(String repository) {
        return Translation.of(() -> app.tokenIfAccepted(repository, RERUN_PERMISSIONS).map(DeliveryApp::credential));
    }

    /** A credential that can only read deployments, or empty if the installation did not accept that right. */
    Optional<GitHubCredential> deploymentToken(String repository) {
        return Translation.of(
                () -> app.tokenIfAccepted(repository, DEPLOYMENT_PERMISSIONS).map(DeliveryApp::credential));
    }

    private static GitHubCredential credential(InstallationToken token) {
        return new GitHubCredential(token.value(), token.expiresAt());
    }
}
