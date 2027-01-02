package dev.asf.projectworkflow.core.domain.model;

/**
 * A kind of new work, with what the workflow that is configured for it must result in. {@code setting} names
 * where its workflow is configured.
 */
public enum WorkKind {
    INTENT("intents", "asf.workflow (ASF_WORKFLOW)", WorkflowResult.CHANGE),
    REVIEW("reviews", "asf.review-workflow (ASF_REVIEW_WORKFLOW)", WorkflowResult.REVIEW),
    TESTS("requests for tests", "asf.tests-workflow (ASF_TESTS_WORKFLOW)", WorkflowResult.CHANGE),
    DIAGNOSIS("diagnoses", "asf.diagnosis-workflow (ASF_DIAGNOSIS_WORKFLOW)", WorkflowResult.DIAGNOSIS),
    INCIDENT("incidents", "asf.incident-workflow (ASF_INCIDENT_WORKFLOW)", WorkflowResult.INCIDENT);

    private final String text;
    private final String setting;
    private final WorkflowResult result;

    WorkKind(String text, String setting, WorkflowResult result) {
        this.text = text;
        this.setting = setting;
        this.result = result;
    }

    public String text() {
        return text;
    }

    public String setting() {
        return setting;
    }

    public WorkflowResult result() {
        return result;
    }
}
