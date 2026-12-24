package dev.asf.workmanagement.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.PlanningRefusal.Reason;
import dev.asf.workmanagement.core.PlanningRefusedException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class IterationTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final WorkflowRef WORKFLOW = new WorkflowRef("simple", "2.0.0");
    private static final Capacity CAPACITY = new Capacity(new BigDecimal(60), new BigDecimal(800), 180, new BigDecimal(40));
    private static final List<String> ROLES = List.of("product-owner", "sponsor");

    private final Iteration iteration = Iteration.createNew("shop", 14, " Faster invoices ", 2, CAPACITY, "ann");

    @Test
    void whatAPersonAddsOrTakesOutIsAChoiceOfTheirs() {
        iteration.carryOver(List.of(new Commitment(7, 1, null, true)), List.of());
        plan(Map.of(7, 1, 118, 3));
        assertNull(iteration.commitment(7).orElseThrow().chosenBy(), "it was there before");
        assertEquals(new Commitment(118, 3, "ann", false), iteration.commitment(118).orElseThrow());

        plan(Map.of(7, 2));
        assertEquals(new Commitment(7, 2, "ann", true), iteration.commitment(7).orElseThrow(), "another version");
        assertEquals(Map.of(118, "ann"), iteration.removed());
        plan(Map.of(7, 2, 118, 3));
        assertEquals(Map.of(), iteration.removed());
    }

    @Test
    void namesTheRevisionAndTheSamePlanChangesNothing() {
        plan(Map.of(118, 3));
        assertEquals(2, iteration.revision());
        plan(Map.of(118, 3));
        assertEquals(2, iteration.revision());
        refused(Reason.CONFLICT, () -> iteration.plan(1, "Other", 2, CAPACITY, Map.of(), "bob"));
        refused(Reason.INVALID, () -> iteration.plan(2, "Other", 13, CAPACITY, Map.of(), "bob"));
        assertEquals("Faster invoices", iteration.goal());
    }

    @Test
    void eachRoleNeedsAnotherPersonAndTheOneWhoSubmittedCanBeOne() {
        submit("d1");
        iteration.decide("d1", "d1", approve("product-owner", "ann"));
        assertEquals(List.of("sponsor"), iteration.submission().missingRoles());
        assertTrue(refused(Reason.CONFLICT, () -> iteration.decide("d1", "d1", approve("sponsor", "ann")))
                .contains("another person"));
        refused(Reason.CONFLICT, () -> iteration.decide("d1", "d1", approve("product-owner", "bob")));
        assertTrue(refused(Reason.CONFLICT, () -> iteration.start("d1", ROLES, WORKFLOW, "ann", NOW)).contains("sponsor"));
        iteration.decide("d1", "d1", approve("sponsor", "bob"));
        iteration.start("d1", ROLES, WORKFLOW, "ann", NOW);
        assertEquals(IterationStatus.ACTIVE, iteration.status());
        assertEquals(NOW.plusSeconds(14 * 24 * 3600), iteration.endsAt());
        assertEquals(WORKFLOW, iteration.workflow());
    }

    @Test
    void anyChangeMakesApprovalsVoid() {
        submit("d1");
        iteration.decide("d1", "d1", approve("product-owner", "ann"));
        plan(Map.of(118, 3));
        assertEquals(IterationStatus.PLANNED, iteration.status());
        assertNull(iteration.submission());
        refused(Reason.CONFLICT, () -> iteration.start("d1", ROLES, WORKFLOW, "ann", NOW));

        submit("d2");
        // The scope that the approver read, that was submitted, and that is there now must be one.
        refused(Reason.CONFLICT, () -> iteration.decide("d1", "d2", approve("sponsor", "bob")));
        refused(Reason.CONFLICT, () -> iteration.decide("d2", "d3", approve("sponsor", "bob")));
        iteration.touched();
        assertEquals(IterationStatus.PLANNED, iteration.status());
    }

    @Test
    void anApprovalForAnotherContentStartsNothing() {
        submit("d1");
        iteration.decide("d1", "d1", approve("product-owner", "ann"));
        iteration.decide("d1", "d1", approve("sponsor", "bob"));
        refused(Reason.CONFLICT, () -> iteration.start("d2", ROLES, WORKFLOW, "ann", NOW));
        refused(Reason.CONFLICT, () -> iteration.start("d1", List.of("legal"), WORKFLOW, "ann", NOW));
    }

    @Test
    void aRefusalNeedsAReasonAndOpensThePlanAgain() {
        submit("d1");
        refused(Reason.INVALID, () -> iteration.decide(
                "d1", "d1", new ScopeDecision("sponsor", "bob", false, " ", NOW)));
        iteration.decide("d1", "d1", new ScopeDecision("sponsor", "bob", false, "Too much", NOW));
        assertEquals(IterationStatus.PLANNED, iteration.status());
        assertEquals("Too much", iteration.submission().decisions().getFirst().comment());
        refused(Reason.CONFLICT, () -> iteration.decide("d1", "d1", approve("product-owner", "ann")));
        // The same scope can be submitted again, and starts over.
        submit("d1");
        assertEquals(ROLES, iteration.submission().missingRoles());
    }

    @Test
    void withoutApproversAPersonStartsIt() {
        iteration.start("d1", List.of(), WORKFLOW, "ann", NOW);
        assertEquals(IterationStatus.ACTIVE, iteration.status());
        refused(Reason.CONFLICT, () -> plan(Map.of(1, 1)));
        iteration.end("ann", NOW);
        iteration.end(null, NOW.plusSeconds(1));
        assertEquals(NOW, iteration.endedAt(), "it ends once");
        assertEquals(1, iteration.getEvents().stream()
                .filter(dev.asf.workmanagement.core.domain.event.IterationEndedEvent.class::isInstance).count());
    }

    private void plan(Map<Integer, Integer> chosen) {
        iteration.plan(iteration.revision(), "Faster invoices", 2, CAPACITY, new LinkedHashMap<>(chosen), "ann");
    }

    private void submit(String digest) {
        iteration.submit(iteration.revision(), digest, ROLES, "ann", NOW);
    }

    private static ScopeDecision approve(String role, String person) {
        return new ScopeDecision(role, person, true, null, NOW);
    }

    private static String refused(Reason reason, Executable action) {
        var refusal = assertThrows(PlanningRefusedException.class, action).refusal();
        assertEquals(reason, refusal.reason());
        return refusal.message();
    }
}
