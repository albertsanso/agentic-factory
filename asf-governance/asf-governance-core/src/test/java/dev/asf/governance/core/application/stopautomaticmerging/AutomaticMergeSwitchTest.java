package dev.asf.governance.core.application.stopautomaticmerging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.core.MergeRefusal;
import dev.asf.governance.core.MergeRejection;
import dev.asf.governance.core.application.InMemorySwitches;
import dev.asf.governance.core.application.resumeautomaticmerging.ResumeAutomaticMergingCommand;
import dev.asf.governance.core.application.resumeautomaticmerging.ResumeAutomaticMergingCommandHandler;
import dev.asf.governance.core.domain.port.Approvers;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Clock;
import java.util.Set;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

/** Who may stop all automatic merging, and who may lift the stop. */
class AutomaticMergeSwitchTest {

    private final InMemorySwitches switches = new InMemorySwitches();

    /** olga is an operator with the role security, otto one without it, sara has the role only, ann neither. */
    private final Approvers approvers = new Approvers() {
        @Override
        public Set<String> rolesOf(String user, WorkItemId workItem) {
            throw new AssertionError("The switch concerns every project");
        }

        @Override
        public Set<String> rolesOf(String user) {
            return user.equals("olga") || user.equals("sara") ? Set.of("security") : Set.of();
        }

        @Override
        public boolean isOperator(String user) {
            return user.equals("olga") || user.equals("otto");
        }
    };

    @Test
    void operatorsAndSecurityApproversStopAndASecondStopChangesNothing() {
        assertEquals(MergeRejection.NOT_ALLOWED, stop("ann"));

        for (var user : Set.of("olga", "otto", "sara")) {
            switches.changes.clear();
            assertEquals(null, stop(user));
            assertTrue(switches.latest().orElseThrow().stopped());
        }

        var first = switches.latest().orElseThrow().actor();
        assertEquals(null, stop("otto"));
        assertEquals(1, switches.changes.size());
        assertEquals(first, switches.latest().orElseThrow().actor());
    }

    @Test
    void onlyAnOperatorWhoIsASecurityApproverLiftsItWithAReason() {
        stop("otto");

        for (var user : Set.of("ann", "otto", "sara")) {
            assertEquals(MergeRejection.MAY_NOT_LIFT, resume(user, "Fixed"));
        }
        assertEquals(MergeRejection.NO_REASON, resume("olga", " "));
        assertEquals(MergeRejection.NO_REASON, resume("olga", null));
        assertTrue(switches.latest().orElseThrow().stopped());

        assertEquals(null, resume("olga", "Fixed"));

        assertEquals(false, switches.latest().orElseThrow().stopped());
        assertEquals("Fixed", switches.latest().orElseThrow().reason());
        // Lifting what is not stopped changes nothing.
        assertEquals(null, resume("olga", "Again"));
        assertEquals(2, switches.changes.size());
    }

    private MergeRejection stop(String actor) {
        return rejection(new StopAutomaticMergingCommandHandler(switches, approvers, Clock.systemUTC())
                .handle(new StopAutomaticMergingCommand(actor)));
    }

    private MergeRejection resume(String actor, String reason) {
        return rejection(new ResumeAutomaticMergingCommandHandler(switches, approvers, Clock.systemUTC())
                .handle(new ResumeAutomaticMergingCommand(reason, actor)));
    }

    private static MergeRejection rejection(DomainCommandResponse response) {
        return response.isSuccess() ? null : ((MergeRefusal) response.getResponse()).rejection();
    }
}
