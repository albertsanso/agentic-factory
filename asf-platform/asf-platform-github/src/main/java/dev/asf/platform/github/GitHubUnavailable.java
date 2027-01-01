package dev.asf.platform.github;

/** GitHub did not answer, or answered that it is overloaded: repeating later may work. */
public class GitHubUnavailable extends RuntimeException {

    public GitHubUnavailable(String message) {
        super(message);
    }

    public GitHubUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}
