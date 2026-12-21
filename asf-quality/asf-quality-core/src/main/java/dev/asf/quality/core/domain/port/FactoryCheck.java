package dev.asf.quality.core.domain.port;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criteria;
import java.util.Set;

/** A check that the factory runs itself. */
public interface FactoryCheck {

    /** The checks of a definition that this one provides. */
    Set<QualityCheck> covers();

    /** Whether it measures the coverage that a definition can ask for. */
    default boolean providesCoverage() {
        return false;
    }

    /** Whether it has something to do for these criteria. */
    default boolean applies(Criteria criteria) {
        return criteria.checks().stream().anyMatch(covers()::contains);
    }

    /**
     * @throws RuntimeException {@code CheckUnavailableException} if it can be tried again, {@code CheckBrokenException}
     *     if it cannot, or its result cannot be read
     */
    CheckResult run(CheckContext context);
}
