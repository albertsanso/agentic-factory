package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.util.Optional;

/** The tags of releases on the platform: what each is called, and which commit has it. */
public class ReleaseTags {

    private final DeliveryTargets targets;
    private final SourceHost host;

    public ReleaseTags(DeliveryTargets targets, SourceHost host) {
        this.targets = targets;
        this.host = host;
    }

    public String name(String repository, String version) {
        return target(repository).tagPrefix() + version;
    }

    /** The commit that has the tag of this version in the repository of the range. */
    public Optional<String> taggedCommit(ReleaseRange range, String version) {
        var target = target(range.repository());
        return host.taggedCommit(
                host.credential(target.github()), target.github(), target.tagPrefix() + version);
    }

    /**
     * Makes sure that {@code name} tags the head of the range. A tag that is there already counts, and one on another
     * commit stays where it is: that commit is returned.
     */
    public Optional<String> create(ReleaseRange range, String name, String message) {
        var github = target(range.repository()).github();
        var credential = host.credential(github);
        var existing = host.taggedCommit(credential, github, name);
        if (existing.isEmpty() && !host.createTag(credential, github, name, range.head(), message)) {
            existing = host.taggedCommit(credential, github, name);
        }
        return existing.filter(commit -> !commit.equals(range.head()));
    }

    /** What is said of a tag that stands in the way. */
    public static String exists(String name, String commit) {
        return "The tag %s exists on commit %s and is not moved: a release of this commit needs another version"
                .formatted(name, commit.substring(0, Math.min(12, commit.length())));
    }

    private DeliveryTarget target(String repository) {
        return targets.find(repository)
                .orElseThrow(() -> new DeliveryRefused("'%s' no longer delivers pull requests".formatted(repository)));
    }
}
