package dev.asf.workmanagement.core;

/** Why a diagnosis was not started. */
public sealed interface DiagnosisRejection {

    record Invalid(String reason) implements DiagnosisRejection {}

    record Refused(String reason) implements DiagnosisRejection {}

    record Unavailable() implements DiagnosisRejection {}
}
