package dev.asf.agentexecution.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which tests cover each criterion of a specification, in the words of the agent with the role {@code agentRole} that
 * tested the work. It is a claim that people judge: nothing here proves it.
 */
public record CriteriaCoverage(String agentRole, List<Entry> criteria) {

    public enum State {
        COVERED,
        NOT_COVERED,
        /** The agent said nothing about the criterion, or its version cannot report on criteria. */
        NOT_REPORTED
    }

    /** {@code reason} says why no test covers the criterion, and may be empty. */
    public record Entry(String id, State state, List<String> tests, String reason) {

        public Entry {
            tests = List.copyOf(tests);
        }
    }

    /** What a report claims about the criterion {@code id}. */
    public record Claim(String id, boolean covered, List<String> tests, String reason) {

        public Claim {
            tests = tests.stream().filter(test -> !test.isBlank()).toList();
        }

        /** A criterion that no test is named for is not covered, whatever the agent says. */
        boolean holds() {
            return covered && !tests.isEmpty();
        }
    }

    public CriteriaCoverage {
        criteria = List.copyOf(criteria);
    }

    /**
     * Joins the criteria of a specification with what a report claims. A claim about an unknown ID counts for nothing,
     * and of two about the same one the worse counts.
     */
    static CriteriaCoverage of(List<SpecificationDetails.Criterion> criteria, String agentRole, List<Claim> claims) {
        Map<String, Claim> byId = new LinkedHashMap<>();
        for (var claim : claims) {
            byId.merge(claim.id(), claim, (first, second) -> first.holds() ? second : first);
        }
        var entries = new ArrayList<Entry>();
        for (var criterion : criteria) {
            var claim = byId.get(criterion.id());
            entries.add(claim == null
                    ? new Entry(criterion.id(), State.NOT_REPORTED, List.of(), "")
                    : new Entry(
                            criterion.id(),
                            claim.holds() ? State.COVERED : State.NOT_COVERED,
                            claim.holds() ? claim.tests() : List.of(),
                            claim.holds() ? "" : claim.reason()));
        }
        return new CriteriaCoverage(agentRole, entries);
    }
}
