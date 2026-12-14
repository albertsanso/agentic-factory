package dev.asf.governance.api;

import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** For the LLM gateway, which asks before each model call. */
public interface BudgetGuard {

    /** Records that a budget is used up, once per run. Empty if there is no such run. */
    Optional<BudgetCheck> check(RunId runId);
}
