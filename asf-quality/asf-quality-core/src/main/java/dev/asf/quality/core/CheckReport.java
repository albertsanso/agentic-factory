package dev.asf.quality.core;

import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import java.util.List;

/** The content of a {@code check-report} artifact. */
public record CheckReport(
        String output,
        boolean defectsFound,
        List<Finding> findings,
        List<Criterion> criteria,
        String vulnerabilityData) {}
