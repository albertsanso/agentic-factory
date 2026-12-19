package dev.asf.governance.core;

/** Why a budget cannot be shown or set. */
public sealed interface BudgetRejection {

    record UnknownWorkItem() implements BudgetRejection {}

    record InvalidAmount(String reason) implements BudgetRejection {}
}
