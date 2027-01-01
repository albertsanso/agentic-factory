package dev.asf.platform.github;

/** GitHub said no, and repeating will not change that. The message is for people and never holds a credential. */
public class GitHubRefused extends RuntimeException {

    private final int status;

    public GitHubRefused(int status, String message) {
        super(message);
        this.status = status;
    }

    /** The status of the answer, or the one that says the same as an error of GraphQL. */
    public int status() {
        return status;
    }
}
