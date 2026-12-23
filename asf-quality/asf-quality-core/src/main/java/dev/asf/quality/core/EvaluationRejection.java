package dev.asf.quality.core;

/** Why a request about evaluations was refused. */
public sealed interface EvaluationRejection {

    /** The request itself is wrong. */
    record Invalid(String reason) implements EvaluationRejection {}

    /** It cannot be done as things are. */
    record Refused(String reason) implements EvaluationRejection {}

    record NotFound() implements EvaluationRejection {}

    /** The configured repositories cannot be asked for. */
    record Unavailable() implements EvaluationRejection {}
}
