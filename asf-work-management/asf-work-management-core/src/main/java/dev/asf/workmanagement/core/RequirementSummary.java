package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.RequirementLevel;
import dev.asf.workmanagement.core.domain.model.RequirementStatus;

/**
 * A requirement in a list, with the title of its latest version. {@code estimate} is the number of work items that
 * it is split into, or null while nobody has split it. {@code covered} of its {@code criteria} have tests that pass.
 */
public record RequirementSummary(
        int number,
        RequirementLevel level,
        Integer parent,
        String title,
        Integer priority,
        String owner,
        int version,
        String repository,
        Integer estimate,
        RequirementStatus status,
        int criteria,
        int covered) {

    static RequirementSummary of(Backlog backlog, int number) {
        var requirement = backlog.find(number).orElseThrow();
        var latest = requirement.latest();
        var criteria = latest.criterionIds().size();
        return new RequirementSummary(
                number,
                requirement.level(),
                requirement.parent(),
                latest.content().title(),
                requirement.priority(),
                requirement.owner(),
                latest.number(),
                latest.content().repository(),
                latest.split() == null ? null : latest.split().slices().size(),
                backlog.status(number),
                criteria,
                criteria - backlog.works(number).open().size());
    }
}
