package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseContents.Delivered;
import dev.asf.changedelivery.core.domain.model.ReleaseContents.Known;
import dev.asf.changedelivery.core.domain.port.SourceHost.ComparedCommit;
import dev.asf.changedelivery.core.domain.port.SourceHost.Comparison;
import dev.asf.changedelivery.core.domain.port.SourceHost.LinkedPullRequest;
import dev.asf.platform.kernel.WorkItemId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Over ranges of repositories that Git itself made. */
class ReleaseContentsTest {

    @TempDir
    Path repository;

    private final Map<String, Delivered> byCommit = new HashMap<>();
    private final Map<Integer, Delivered> byNumber = new HashMap<>();
    private final Map<String, List<LinkedPullRequest>> pullRequests = new HashMap<>();
    private String released;

    @BeforeEach
    void makeRepository() {
        git("init", "-q", "-b", "main");
        released = commit("Released");
    }

    @Test
    void takesTheWorkOfAMergeCommitWithAllThatItBrings() {
        branch("asf/one");
        var first = commit("Factory");
        var people = commit("People on the branch of the factory");
        var merge = merge("asf/one");
        var work = factory(1, true);
        byCommit.put(merge, work);

        var contents = read();

        assertEquals(1, contents.work().size());
        assertEquals(work.workItemId(), contents.work().getFirst().workItemId());
        assertEquals(Set.of(merge, people, first), Set.copyOf(contents.work().getFirst().commits()));
        assertEquals(List.of(), contents.outside());
        assertEverythingIsAccountedFor(contents);
    }

    @Test
    void takesTheWorkOfASquashedMerge() {
        var squash = commit("Squashed");
        byCommit.put(squash, factory(1, true));

        var contents = read();

        assertEquals(List.of(squash), contents.work().getFirst().commits());
        assertEverythingIsAccountedFor(contents);
    }

    @Test
    void putsTheCommitsOfARebasedPullRequestIntoOneWorkItem() {
        var first = commit("First, rebased");
        var last = commit("Last, rebased");
        var work = factory(4, true);
        // Only the last one is known; GitHub says of which pull request the other one is.
        byCommit.put(last, work);
        byNumber.put(4, work);
        pullRequests.put(first, List.of(request(4, true)));

        var contents = read();

        assertEquals(1, contents.work().size());
        assertEquals(List.of(first, last), contents.work().getFirst().commits());
        assertEverythingIsAccountedFor(contents);
    }

    @Test
    void namesAPullRequestOfAPersonAndADirectPush() {
        branch("feature");
        var theirs = commit("Their work");
        var merge = merge("feature");
        var direct = commit("Pushed directly");
        pullRequests.put(merge, List.of(request(9, true)));
        // An open pull request that holds the commit does not say how it came there.
        pullRequests.put(direct, List.of(request(10, false)));

        var contents = read();

        assertEquals(List.of(), contents.work());
        assertEquals(2, contents.outside().size());
        assertEquals(9, contents.outside().get(0).pullRequest());
        assertEquals(Set.of(merge, theirs), Set.copyOf(contents.outside().get(0).commits()));
        assertNull(contents.outside().get(1).pullRequest());
        assertEquals(direct, contents.outside().get(1).commit());
        assertEquals("Pushed directly", contents.outside().get(1).title());
        assertEverythingIsAccountedFor(contents);
    }

    @Test
    void holdsAMergeThatTheFactoryHasNotRecorded() {
        branch("asf/one");
        commit("Factory");
        var merge = merge("asf/one");
        var work = factory(3, false);
        byNumber.put(3, work);
        pullRequests.put(merge, List.of(request(3, true)));

        var contents = read();

        assertEquals(List.of(work.workItemId()), contents.unrecorded());
        assertEquals(work.workItemId(), contents.work().getFirst().workItemId());
    }

    @Test
    void findsAMergeOfTheFactoryThatLiesBehindAnotherMerge() {
        branch("asf/one");
        commit("Factory");
        branch("feature", released);
        commit("Theirs");
        var factoryMerge = merge("asf/one");
        var work = factory(1, true);
        byCommit.put(factoryMerge, work);
        // main is moved to the branch of the person, who merged main into it: the first parents run through theirs.
        git("checkout", "-q", "-b", "other", "main");
        commit("More of theirs");
        git("merge", "-q", "--no-ff", "-m", "Merge main", factoryMerge);
        git("branch", "-q", "-f", "main", "HEAD");
        git("checkout", "-q", "main");

        var contents = read();

        assertEquals(work.workItemId(), contents.work().getFirst().workItemId());
        assertEverythingIsAccountedFor(contents);
    }

    @Test
    void findsNothingInAnEmptyRange() {
        var contents = read();

        assertEquals(new ReleaseContents(List.of(), List.of(), List.of()), contents);
    }

    private ReleaseContents read() {
        return ReleaseContents.of(head(), "main", comparison(), new Known(byCommit, byNumber), pullRequests);
    }

    private void assertEverythingIsAccountedFor(ReleaseContents contents) {
        var accounted = new HashSet<String>();
        contents.work().forEach(work -> accounted.addAll(work.commits()));
        contents.outside().forEach(outside -> accounted.addAll(outside.commits()));
        assertEquals(Set.copyOf(git("rev-list", released + "..main").lines().toList()), accounted);
    }

    private Comparison comparison() {
        var commits = new ArrayList<ComparedCommit>();
        git("log", "--reverse", "--topo-order", "--format=%H|%P|%s", released + "..main").lines().forEach(line -> {
            var parts = line.split("\\|", 3);
            commits.add(new ComparedCommit(
                    parts[0], Arrays.asList(parts[1].split(" ")), parts[2], "ann"));
        });
        return new Comparison(Comparison.Relation.AHEAD, commits);
    }

    private static Delivered factory(int number, boolean merged) {
        return new Delivered(new WorkItemId(UUID.randomUUID()), number, "https://github.test/" + number, merged);
    }

    private static LinkedPullRequest request(int number, boolean merged) {
        return new LinkedPullRequest(number, "https://github.test/" + number, "Pull " + number, merged, "main", null);
    }

    private String head() {
        return git("rev-parse", "main").strip();
    }

    private void branch(String name) {
        branch(name, "main");
    }

    private void branch(String name, String from) {
        git("checkout", "-q", "-b", name, from);
    }

    private String commit(String message) {
        git("commit", "-q", "--allow-empty", "-m", message);
        return git("rev-parse", "HEAD").strip();
    }

    private String merge(String branch) {
        git("checkout", "-q", "main");
        git("merge", "-q", "--no-ff", "-m", "Merge " + branch, branch);
        return git("rev-parse", "HEAD").strip();
    }

    private String git(String... arguments) {
        var command = new ArrayList<>(List.of(
                "git", "-C", repository.toString(), "-c", "user.name=Test", "-c", "user.email=test@example.invalid",
                "-c", "commit.gpgsign=false"));
        command.addAll(List.of(arguments));
        try {
            var builder = new ProcessBuilder(command).redirectErrorStream(true);
            builder.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            var process = builder.start();
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0 || !Files.isDirectory(repository)) {
                throw new IllegalStateException(String.join(" ", arguments) + ": " + output);
            }
            return output;
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
