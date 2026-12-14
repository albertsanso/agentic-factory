package dev.asf.llmgateway.core;

/** The control plane says that nothing is left for the run. The message tells a person which budget and why. */
public class BudgetUsedUp extends RuntimeException {

    public BudgetUsedUp(String message) {
        super(message);
    }
}
