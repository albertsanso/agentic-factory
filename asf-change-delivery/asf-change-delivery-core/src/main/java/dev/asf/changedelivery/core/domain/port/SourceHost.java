package dev.asf.changedelivery.core.domain.port;

/**
 * The platform that holds the repository and its pull requests. {@code repository} is {@code owner/name}. A
 * permanent failure throws {@code DeliveryRefused}; anything else may pass when repeated.
 */
public interface SourceHost {

    /** A credential for this repository alone, which expires within an hour. */
    Credential credential(String repository);

    String defaultBranch(Credential credential, String repository);

    /**
     * Opens a pull request of {@code branch} against {@code base}, or returns the one that exists for the branch,
     * whether it is open or closed.
     */
    PullRequest openPullRequest(
            Credential credential, String repository, String branch, String base, String title, String body);

    /** Closes the pull request of {@code branch}, if there is one, and deletes the branch. Repeating it is harmless. */
    void withdraw(Credential credential, String repository, String branch);

    record PullRequest(int number, String url) {}
}
