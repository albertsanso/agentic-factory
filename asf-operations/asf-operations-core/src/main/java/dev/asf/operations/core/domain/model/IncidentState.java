package dev.asf.operations.core.domain.model;

/** Every state but {@code CLOSED} is open: an alert that arrives joins the incident. */
public enum IncidentState {
    OPEN,
    ANALYSING,
    REPORTED,
    ACTING,
    CLOSED
}
