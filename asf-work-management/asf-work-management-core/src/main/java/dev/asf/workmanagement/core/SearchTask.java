package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import java.util.UUID;

/** One claimed search of a repository. {@code searchId} and {@code attempt} name its sandbox. */
public record SearchTask(
        UUID campaign,
        String repository,
        int criterionRevision,
        int attempt,
        UUID searchId,
        SearchCriterion criterion) {}
