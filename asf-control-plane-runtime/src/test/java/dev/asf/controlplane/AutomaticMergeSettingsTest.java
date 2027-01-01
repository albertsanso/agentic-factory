package dev.asf.controlplane;

import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.governance.core.application.drawmergesample.DrawMergeSampleCommandHandler;
import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.albertsanso.commons.command.SynchronousCommandBus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AutomaticMergeSettingsTest {

    @Test
    void anImpossibleNumberOfWaitingReviewsNamesTheSetting() {
        assertThat(BusConfiguration.positive(1)).isEqualTo(1);
        for (var impossible : new int[] {0, -1}) {
            assertThatThrownBy(() -> BusConfiguration.positive(impossible))
                    .hasMessageContaining("asf.automatic-merge.max-waiting-reviews");
        }
    }

    /** The real use case behind the subscription, with a draw that would give another answer the second time. */
    @Test
    void anEventOfAMergeThatIsDeliveredAgainDrawsNothing() {
        var id = new WorkItemId(UUID.randomUUID());
        var stored = new LinkedHashMap<WorkItemId, MergeSample>();
        var drawn = new ArrayList<Integer>();
        var samples = (MergeSampleRepository) Proxy.newProxyInstance(
                MergeSampleRepository.class.getClassLoader(), new Class<?>[] {MergeSampleRepository.class},
                (_, method, arguments) -> switch (method.getName()) {
                    case "find" -> Optional.ofNullable(stored.get((WorkItemId) arguments[0]));
                    case "insertIfAbsent" -> {
                        var sample = (MergeSample) arguments[0];
                        stored.putIfAbsent(sample.workItemId(), sample);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var workItems = (WorkItemApi) Proxy.newProxyInstance(
                WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class},
                (_, _, _) -> Optional.of(new WorkItemView(
                        id, "demo", "default", "Do it", WorkItemStatus.DONE, "test", null, List.of(), 0,
                        new WorkflowRef("simple", "2.0.0"), "ann", false)));
        var projects = (Projects) Proxy.newProxyInstance(
                Projects.class.getClassLoader(), new Class<?>[] {Projects.class}, (_, _, _) -> Optional.empty());
        RandomGenerator random = new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new UnsupportedOperationException();
            }

            @Override
            public int nextInt(int bound) {
                drawn.add(bound);
                return 0;
            }
        };
        var commands = new SynchronousCommandBus(List.of(
                new DrawMergeSampleCommandHandler(samples, workItems, projects, random, Clock.systemUTC())));
        var subscription = new ContextConfiguration().drawSampleOfAnAutomaticMerge(commands);
        var event = new PullRequestMerged(id, "abc", "asf[bot]", true, null);

        subscription.handler().accept(UUID.randomUUID(), event);
        subscription.handler().accept(UUID.randomUUID(), event);

        assertThat(stored).hasSize(1);
        assertThat(drawn).hasSize(1);
    }
}

