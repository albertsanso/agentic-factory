package dev.asf.governance.core.application.decidemergesample;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.application.FakeProjects;
import dev.asf.governance.core.application.InMemorySamples;
import dev.asf.governance.core.application.drawmergesample.DrawMergeSampleCommand;
import dev.asf.governance.core.application.drawmergesample.DrawMergeSampleCommandHandler;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** Which merges are drawn for review, and who reviews them. */
class MergeSampleTest {

    private static final String COMMIT = "abc123";
    private static final WorkItemId ID = new WorkItemId(new UUID(0, 1));

    private final InMemorySamples samples = new InMemorySamples();
    private final FakeProjects projects = new FakeProjects();

    /** What the next draw of a number from 0 to 99 gives. */
    private int number;

    private int share = 100;

    @Test
    void drawsTheShareOfTheProjectOnce() {
        for (var drawn : List.of(
                new int[] {1, 0, 1}, new int[] {1, 1, 0}, new int[] {50, 49, 1}, new int[] {50, 50, 0},
                new int[] {100, 99, 1}, new int[] {100, 0, 1})) {
            samples.stored.clear();
            share = drawn[0];
            number = drawn[1];

            draw(true);

            assertEquals(
                    drawn[2] == 1 ? MergeSampleState.WAITING : MergeSampleState.NOT_DRAWN,
                    state(),
                    share + " % with " + number);
        }
    }

    @Test
    void aRepetitionDrawsNothingAndAMergeByAPersonIsNeverDrawn() {
        draw(false);
        assertTrue(samples.stored.isEmpty());

        share = 1;
        number = 50;
        draw(true);
        number = 0;
        draw(true);

        assertEquals(MergeSampleState.NOT_DRAWN, state());
    }

    @Test
    void aCodeOwnerWhoDidNotRequestTheWorkDecidesOnce() {
        draw(true);

        assertEquals(MergeRejection.REQUESTER, decide("ann", false, null, COMMIT));
        assertEquals(MergeRejection.NOT_A_REVIEWER, decide("carol", false, null, COMMIT));
        assertEquals(MergeRejection.ANOTHER_COMMIT, decide("bob", false, null, "def"));
        assertEquals(MergeRejection.NO_DESCRIPTION, decide("bob", true, " ", COMMIT));
        assertEquals(MergeSampleState.WAITING, state());

        assertNull(decide("bob", true, "It drops the last line", COMMIT));

        assertEquals(MergeSampleState.DEFECT, state());
        assertEquals("It drops the last line", samples.stored.get(ID).description());
        assertEquals(MergeRejection.ALREADY_DECIDED, decide("dora", false, null, COMMIT));
        assertEquals("bob", samples.stored.get(ID).decidedBy());
    }

    @Test
    void whatWasNotDrawnOrNotMergedHasNothingToDecide() {
        assertEquals(MergeRejection.UNKNOWN, decide("bob", false, null, COMMIT));
        share = 1;
        number = 99;
        draw(true);
        assertEquals(MergeRejection.NOT_DRAWN, decide("bob", false, null, COMMIT));
    }

    private MergeSampleState state() {
        return samples.stored.get(ID).state();
    }

    private void draw(boolean automatic) {
        projects.projects.put("shop", new ProjectView(
                "shop", "Shop", "low", new WorkflowRef("simple", "2.0.0"), null, null, Map.of(), null,
                new ProjectView.AutomaticMerge(1, share)));
        RandomGenerator random = new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new AssertionError();
            }

            @Override
            public int nextInt(int bound) {
                assertEquals(100, bound);
                return number;
            }
        };
        var workItems = (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class},
                (_, _, _) -> Optional.of(new WorkItemView(
                        ID, "demo", "shop", "Do it", WorkItemStatus.DONE, "test", null, List.of(), 0,
                        new WorkflowRef("simple", "2.0.0"), "ann", false)));
        new DrawMergeSampleCommandHandler(samples, workItems, projects, random, Clock.systemUTC())
                .handle(new DrawMergeSampleCommand(ID, COMMIT, automatic));
    }

    private MergeRejection decide(String actor, boolean defect, String description, String commit) {
        Approvers approvers = new Approvers() {
            @Override
            public Set<String> rolesOf(String user, WorkItemId workItem) {
                // carol has no access to the project, or no role in it.
                return user.equals("carol") ? Set.of() : Set.of("code-owner");
            }

            @Override
            public Set<String> rolesOf(String user) {
                throw new AssertionError("What counts is the role in the project");
            }
        };
        var response = new DecideMergeSampleCommandHandler(samples, approvers, Clock.systemUTC())
                .handle(new DecideMergeSampleCommand(ID, commit, defect, description, actor));
        return response.isSuccess() ? null : ((MergeRefusal) response.getResponse()).rejection();
    }
}
