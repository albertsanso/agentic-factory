package dev.asf.projectworkflow.core;

/** The steps of setting up a project, before the review of everything. */
public enum SetupStep {
    /** Key, name, risk class and budgets. */
    BASICS,
    /** The workflow version, and the approvals that the project adds. */
    TEMPLATE,
    /** Repositories, members and approvers. */
    PEOPLE,
    /** How the project iterates. */
    ITERATIONS
}
