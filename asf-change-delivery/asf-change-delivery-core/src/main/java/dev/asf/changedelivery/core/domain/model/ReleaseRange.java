package dev.asf.changedelivery.core.domain.model;

import java.util.Objects;

/**
 * What a release holds of one repository: the commits after {@code from} up to {@code head}. {@code repository} is the
 * configured name and {@code github} the {@code owner/name}. {@code requested} is the commit that a person chose, or null
 * for the latest of the base branch. {@code head} and {@code contents} are null until the range was read, and
 * {@code problem} says why it could not be. {@code build} is that of {@code head}, as it was judged last. Once the
 * release is signed, {@code tag} is the tag on {@code head}, or {@code tagProblem} says why there is none yet.
 */
public record ReleaseRange(
        String repository,
        String github,
        String requested,
        String from,
        String head,
        ReleaseContents contents,
        String problem,
        ReleaseBuild build,
        String tag,
        String tagProblem) {

    public ReleaseRange {
        Objects.requireNonNull(repository, "repository must not be null");
        Objects.requireNonNull(github, "github must not be null");
        Objects.requireNonNull(from, "from must not be null");
    }

    /** One of a release that is not signed, which has no tag. */
    public ReleaseRange(
            String repository,
            String github,
            String requested,
            String from,
            String head,
            ReleaseContents contents,
            String problem,
            ReleaseBuild build) {
        this(repository, github, requested, from, head, contents, problem, build, null, null);
    }

    public ReleaseRange tagged(String name) {
        return new ReleaseRange(repository, github, requested, from, head, contents, problem, build, name, null);
    }

    public ReleaseRange tagFailed(String why) {
        return new ReleaseRange(repository, github, requested, from, head, contents, problem, build, tag, why);
    }

    /** A range that is still to be read. */
    public static ReleaseRange unread(String repository, String github, String from, String requested) {
        return new ReleaseRange(repository, github, requested, from, null, null, null, null);
    }

    /** The same range, to be read again, up to {@code commit} or the latest one. */
    public ReleaseRange again(String commit) {
        return unread(repository, github, from, commit);
    }

    /** {@code start} is the commit that {@code from} names, which may be a tag until it was read. */
    public ReleaseRange read(String start, String commit, ReleaseContents found) {
        return new ReleaseRange(repository, github, requested, start, commit, found, null, null);
    }

    public ReleaseRange failed(String why) {
        return new ReleaseRange(repository, github, requested, from, null, null, why, null);
    }

    public ReleaseRange built(ReleaseBuild judged) {
        return new ReleaseRange(repository, github, requested, from, head, contents, problem, judged);
    }

    /** Whether nothing was merged since the last release, so the repository is left out. */
    public boolean nothingNew() {
        return from.equals(head);
    }
}
