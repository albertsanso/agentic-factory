package dev.asf.changedelivery.core.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.ReleaseDetails;
import dev.asf.changedelivery.core.ReleaseReader;
import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommand;
import dev.asf.changedelivery.core.application.cancelrelease.CancelReleaseCommandHandler;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommand;
import dev.asf.changedelivery.core.application.changerelease.ChangeReleaseCommandHandler;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommand;
import dev.asf.changedelivery.core.application.preparerelease.PrepareReleaseCommandHandler;
import dev.asf.changedelivery.core.application.readrelease.ReadReleaseCommand;
import dev.asf.changedelivery.core.application.readrelease.ReadReleaseCommandHandler;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.Follow;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost.ComparedCommit;
import dev.asf.changedelivery.core.domain.port.SourceHost.Comparison;
import dev.asf.changedelivery.core.domain.port.SourceHost.LinkedPullRequest;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The scenarios of preparing and reading releases, over a platform whose commits the test names. */
class ReleaseHandlersTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    private final FakeHost host = new FakeHost();
    private final InMemoryChangeSets changeSets = new InMemoryChangeSets(null);
    private final Releases releases = new Releases();
    private Set<String> repositories = Set.of("api");
    private CompiledWorkflow.Release rules = new CompiledWorkflow.Release(List.of("release-manager"), false, false);
    private final DeliveryTargets targets = name -> name.equals("docs")
            ? Optional.empty()
            : Optional.of(new DeliveryTarget("acme/" + name, "main"));

    private static final class Releases implements ReleaseRepository {

        final List<Release> rows = new ArrayList<>();

        @Override
        public Optional<Release> find(String project, int number) {
            return rows.stream()
                    .filter(row -> row.project().equals(project) && row.number() == number)
                    .findFirst()
                    .map(row -> copy(row, row.revision()));
        }

        @Override
        public List<Release> all(String project) {
            return rows.stream()
                    .filter(row -> row.project().equals(project))
                    .map(row -> copy(row, row.revision()))
                    .toList()
                    .reversed();
        }

        @Override
        public boolean insert(Release release) {
            return rows.add(copy(release, release.revision()));
        }

        @Override
        public boolean update(Release release) {
            for (var i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (row.number() == release.number() && row.project().equals(release.project())) {
                    if (row.revision() != release.revision()) {
                        return false;
                    }
                    rows.set(i, copy(release, release.revision() + 1));
                    return true;
                }
            }
            return false;
        }

        private static Release copy(Release r, int revision) {
            return Release.createExisting(
                    r.project(), r.number(), r.version(), r.state(), revision, r.createdBy(), r.createdAt(),
                    r.ranges(), r.statements(), r.reading(), r.notes());
        }
    }

    private Projects projects() {
        return (Projects) Proxy.newProxyInstance(
                Projects.class.getClassLoader(), new Class<?>[] {Projects.class}, (_, method, arguments) ->
                        switch (method.getName()) {
                            case "find" -> Optional.of(new ProjectView(
                                    (String) arguments[0], "Shop", "low", new WorkflowRef("signed", "1.0.0"), null,
                                    null, Map.of()));
                            case "repositoriesOf" -> repositories;
                            default -> throw new UnsupportedOperationException(method.getName());
                        });
    }

    private Workflows workflows() {
        var workflow = new CompiledWorkflow(
                "signed", "1.0.0", List.of(new CompiledWorkflow.Stage("implement", "coder", null, null)),
                CompiledWorkflow.Result.CHANGE, null, null, rules);
        return (Workflows) Proxy.newProxyInstance(
                Workflows.class.getClassLoader(), new Class<?>[] {Workflows.class},
                (_, method, _) -> Optional.of(workflow));
    }

    private int prepare(String version, Map<String, String> from, Map<String, String> commits) {
        var response = new PrepareReleaseCommandHandler(releases, targets, projects(), workflows(), CLOCK)
                .handle(new PrepareReleaseCommand("shop", version, from, commits, "ann"));
        return (Integer) response.getResponse();
    }

    private ReleaseDetails read(int number) {
        new ReadReleaseCommandHandler(releases, changeSets, targets, host)
                .handle(new ReadReleaseCommand("shop", number));
        return details(number);
    }

    private ReleaseDetails details(int number) {
        return new ReleaseReader(projects()).of(releases.find("shop", number).orElseThrow());
    }

    /** Commits on {@code main} after {@code base}, each the child of the one before it. */
    private void merged(String base, String... commits) {
        var compared = new ArrayList<ComparedCommit>();
        var parent = base;
        for (var sha : commits) {
            compared.add(new ComparedCommit(sha, List.of(parent), "Commit " + sha, "ann"));
            host.comparisons.put(base + "..." + sha, new Comparison(Comparison.Relation.AHEAD, List.copyOf(compared)));
            parent = sha;
        }
        for (var sha : commits) {
            host.comparisons.put(
                    sha + "..." + parent, new Comparison(Comparison.Relation.AHEAD, List.of()));
        }
        host.branchHeads.put("main", parent);
    }

    private WorkItemId delivered(String mergeCommit, int number, ChangeSetStatus status) {
        var id = new WorkItemId(UUID.randomUUID());
        var follow = new Follow(
                null, null, false, Set.of(), Set.of(), 0, null, null, null,
                status == ChangeSetStatus.MERGED ? mergeCommit : null, null, null, List.of(), null, null);
        changeSets.rows.put(id, ChangeSet.createExisting(
                id, new RunId(UUID.randomUUID()), "api", "base", "digest", "asf/" + id, null, number,
                "https://pr/" + number, status, null, AT, follow));
        return id;
    }

    private void sign(int number) {
        var release = releases.find("shop", number).orElseThrow();
        assertTrue(release.submit());
        assertTrue(release.signed());
        assertTrue(releases.update(release));
    }

    private static List<WorkItemId> work(ReleaseDetails release) {
        return release.ranges().stream()
                .flatMap(range -> range.contents().work().stream())
                .map(work -> work.workItemId())
                .toList();
    }

    private String refused(Runnable action) {
        return assertThrows(ReleaseRefusedException.class, action::run).getMessage();
    }

    @Test
    void workMergedAfterAReleaseGoesIntoTheNextOne() {
        var first = delivered("c1", 1, ChangeSetStatus.MERGED);
        merged("v0", "c1");
        var one = prepare("1.0", Map.of("api", "v0"), Map.of());
        assertEquals(List.of(first), work(read(one)));
        sign(one);
        var later = delivered("c2", 2, ChangeSetStatus.MERGED);
        merged("c1", "c2");

        var next = read(prepare("1.1", Map.of(), Map.of()));

        assertEquals("c1", next.ranges().getFirst().from());
        assertEquals("c2", next.ranges().getFirst().head());
        assertEquals(List.of(later), work(next));
    }

    @Test
    void anEarlierCommitLeavesTheRestForTheNextRelease() {
        var first = delivered("c1", 1, ChangeSetStatus.MERGED);
        var second = delivered("c2", 2, ChangeSetStatus.MERGED);
        merged("v0", "c1", "c2");

        var one = prepare("1.0", Map.of("api", "v0"), Map.of("api", "c1"));

        assertEquals(List.of(first), work(read(one)));
        sign(one);
        merged("c1", "c2");
        assertEquals(List.of(second), work(read(prepare("1.1", Map.of(), Map.of()))));
    }

    @Test
    void theFirstReleaseNeedsACommitToStartFrom() {
        var message = refused(() -> prepare("1.0", Map.of(), Map.of()));

        assertTrue(message.contains("'api'"), message);
        assertEquals(List.of(), releases.rows);
    }

    @Test
    void refusesACommitThatDoesNotFollowAndNamesTheRepository() {
        merged("v0", "c1");
        host.comparisons.put("v0...side", new Comparison(Comparison.Relation.DIVERGED, List.of()));
        host.comparisons.put("side...c1", new Comparison(Comparison.Relation.DIVERGED, List.of()));
        host.comparisons.put("old...c1", new Comparison(Comparison.Relation.AHEAD, List.of()));
        host.comparisons.put("v0...old", new Comparison(Comparison.Relation.BEHIND, List.of()));
        var number = prepare("1.0", Map.of("api", "v0"), Map.of("api", "side"));

        var notOnBranch = read(number).ranges().getFirst();
        change(number, Map.of("api", "old"));
        var behind = read(number).ranges().getFirst();

        assertEquals("api", notOnBranch.repository());
        assertTrue(notOnBranch.problem().contains("not on the branch main"), notOnBranch.problem());
        assertTrue(behind.problem().contains("does not descend"), behind.problem());
        assertNull(behind.head());
    }

    private void change(int number, Map<String, String> commits) {
        var revision = releases.find("shop", number).orElseThrow().revision();
        new ChangeReleaseCommandHandler(releases)
                .handle(new ChangeReleaseCommand("shop", number, revision, commits, null, false));
    }

    @Test
    void onlyOneReleaseIsOpenAndAVersionIsUsedOnce() {
        merged("v0", "c1");
        var one = prepare("1.0", Map.of("api", "v0"), Map.of());

        var open = refused(() -> prepare("1.1", Map.of("api", "v0"), Map.of()));
        assertTrue(open.contains("Release 1 (1.0)"), open);
        read(one);
        sign(one);
        assertTrue(refused(() -> prepare("1.0", Map.of(), Map.of())).contains("1.0"));
        assertEquals(1, releases.rows.size());
    }

    @Test
    void aCancelledReleaseFreesItsVersion() {
        var one = prepare("1.0", Map.of("api", "v0"), Map.of());
        new CancelReleaseCommandHandler(releases)
                .handle(new CancelReleaseCommand("shop", one, 1));

        assertEquals(ReleaseState.CANCELLED, releases.find("shop", one).orElseThrow().state());
        assertEquals(2, prepare("1.0", Map.of("api", "v0"), Map.of()));
        assertTrue(refused(() -> new CancelReleaseCommandHandler(releases)
                        .handle(new CancelReleaseCommand("shop", 2, 7)))
                .contains("changed after you had read it"));
    }

    @Test
    void aWorkflowWithoutReleasesAndTheDefaultProjectHaveNone() {
        rules = null;
        var none = refused(() -> prepare("1.0", Map.of("api", "v0"), Map.of()));
        var defaulted = refused(() -> new PrepareReleaseCommandHandler(releases, targets, projects(), workflows(), CLOCK)
                .handle(new PrepareReleaseCommand("default", "1.0", Map.of(), Map.of(), "ann")));

        assertTrue(none.contains("signed@1.0.0 says nothing about releases"), none);
        assertTrue(defaulted.contains("default project"), defaulted);
    }

    @Test
    void leavesOutRepositoriesWithoutPullRequestsAndWithNothingNew() {
        repositories = Set.of("api", "docs", "web");
        merged("v0", "c1");
        host.comparisons.put("c1...c1", new Comparison(Comparison.Relation.IDENTICAL, List.of()));

        var release = read(prepare("1.0", Map.of("api", "v0", "web", "c1"), Map.of()));

        assertEquals(List.of("api"), release.ranges().stream().map(range -> range.repository()).toList());
        assertEquals(List.of("docs", "web"), release.leftOut());
    }

    @Test
    void namesAPullRequestOfAPersonAsAChangeFromOutside() {
        merged("v0", "c1");
        host.pullRequestsOfCommits.put(
                "c1", List.of(new LinkedPullRequest(9, "https://pr/9", "Theirs", true, "main", "c1")));

        var release = read(prepare("1.0", Map.of("api", "v0"), Map.of()));

        assertEquals(9, release.ranges().getFirst().contents().outside().getFirst().pullRequest());
        assertEquals(List.of(), work(release));
    }

    @Test
    void countsARebasedPullRequestAsItsWorkItem() {
        var work = delivered("c2", 4, ChangeSetStatus.MERGED);
        merged("v0", "c1", "c2");
        host.pullRequestsOfCommits.put(
                "c1", List.of(new LinkedPullRequest(4, "https://pr/4", "Factory", true, "main", "c2")));

        var release = read(prepare("1.0", Map.of("api", "v0"), Map.of()));

        assertEquals(List.of(work), work(release));
        assertEquals(List.of(), release.ranges().getFirst().contents().outside());
    }

    @Test
    void saysThatAMergeIsNotRecordedYet() {
        var work = delivered("c1", 3, ChangeSetStatus.OPEN);
        merged("v0", "c1");
        host.pullRequestsOfCommits.put(
                "c1", List.of(new LinkedPullRequest(3, "https://pr/3", "Factory", true, "main", "c1")));

        var release = read(prepare("1.0", Map.of("api", "v0"), Map.of()));

        assertEquals(List.of(work), release.ranges().getFirst().contents().unrecorded());
    }

    @Test
    void showsWhyARangeWasRefusedByThePlatform() {
        // The fake refuses a comparison that it does not know, as the platform refuses one that is too long.
        host.branchHeads.put("main", "c1");

        var release = read(prepare("1.0", Map.of("api", "v0"), Map.of()));

        assertTrue(release.ranges().getFirst().problem().contains("No comparison"));
    }
}
