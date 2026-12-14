package dev.asf.llmgateway.core;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides before each model call whether a run may make it. The control plane decides that a budget is used up.
 * While it cannot say, because it is unreachable or has not yet taken the usage of the run, the gateway keeps
 * the run within what was left at the last answer, less what its calls cost since.
 */
public class RunAllowance {

    private static final Logger log = LoggerFactory.getLogger(RunAllowance.class);

    /** Far more than can be active at once. */
    private static final int REMEMBERED_RUNS = 10_000;

    private static final BigDecimal CENT = new BigDecimal("0.01");

    private final BudgetGuard guard;
    private final UsageRecorder usage;

    /** What is left to each of the runs used last. */
    private final Map<RunId, BigDecimal> left = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {

        @Override
        protected boolean removeEldestEntry(Map.Entry<RunId, BigDecimal> eldest) {
            return size() > REMEMBERED_RUNS;
        }
    });

    public RunAllowance(BudgetGuard guard, UsageRecorder usage) {
        this.guard = guard;
        this.usage = usage;
    }

    /**
     * @throws BudgetUsedUp if the control plane says that nothing is left
     * @throws ModelFailure if the run is unknown, or, to be tried again, if the budget cannot be checked and
     *     nothing is known to be left
     */
    public void require(RunId runId) {
        // Asking while usage waits would miss its cost.
        if (!usage.waits(runId)) {
            Optional<BudgetCheck> check;
            try {
                check = guard.check(runId);
            } catch (RuntimeException e) {
                log.warn("Cannot check the budget of run {}: {}", runId, e.toString());
                requireRemembered(runId, e);
                return;
            }
            decide(runId, check.orElseThrow(() -> new ModelFailure("Unknown run " + runId, false, null)));
            return;
        }
        requireRemembered(runId, null);
    }

    /** Takes the cost of an answered call off what is left, until the control plane says it anew. */
    public void spent(RunId runId, BigDecimal costUsd) {
        left.computeIfPresent(runId, (_, remaining) -> remaining.subtract(costUsd));
    }

    private void decide(RunId runId, BudgetCheck check) {
        var ofRun = check.runBudgetUsd().subtract(check.runCostUsd());
        var ofWorkItem = check.workItemBudgetUsd().subtract(check.workItemCostUsd());
        left.put(runId, ofRun.min(ofWorkItem));
        // The work item first: if both are used up, a retry alone does not help.
        if (ofWorkItem.signum() <= 0) {
            throw usedUp("the work item", check.workItemCostUsd(), check.workItemBudgetUsd());
        }
        if (ofRun.signum() <= 0) {
            throw usedUp("this run", check.runCostUsd(), check.runBudgetUsd());
        }
    }

    private void requireRemembered(RunId runId, RuntimeException cause) {
        var remaining = left.get(runId);
        if (remaining == null || remaining.signum() <= 0) {
            throw new ModelFailure("The budget of this run cannot be checked at the moment", true, cause);
        }
    }

    private static BudgetUsedUp usedUp(String whose, BigDecimal costUsd, BigDecimal budgetUsd) {
        return new BudgetUsedUp("The budget of %s is used up: $%s of $%s spent"
                .formatted(whose, dollars(costUsd), dollars(budgetUsd)));
    }

    /** In dollars and cents; amounts below a cent in full, so that they do not read as nothing. */
    private static String dollars(BigDecimal amount) {
        return amount.signum() > 0 && amount.compareTo(CENT) < 0
                ? amount.stripTrailingZeros().toPlainString()
                : amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
