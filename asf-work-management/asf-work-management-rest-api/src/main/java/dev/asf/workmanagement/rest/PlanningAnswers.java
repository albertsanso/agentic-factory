package dev.asf.workmanagement.rest;

import dev.asf.workmanagement.core.PlanningRefusal;
import dev.asf.workmanagement.core.PlanningRefusedException;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

/** How a refusal about requirements or iterations is answered. */
final class PlanningAnswers {

    private PlanningAnswers() {}

    /** {@code subject} names the criterion, work item or field that the message is about. */
    static ResponseEntity<?> refused(Object response) {
        var refusal = (PlanningRefusal) response;
        var status = switch (refusal.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case UNKNOWN -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        var problem = ProblemDetail.forStatusAndDetail(status, refusal.message());
        if (refusal.subject() != null) {
            problem.setProperty("subject", refusal.subject());
        }
        return ResponseEntity.of(problem).build();
    }

    /** The values of a request are checked as they are taken from it, before anything is asked. */
    static ResponseEntity<?> checked(Supplier<ResponseEntity<?>> request) {
        try {
            return request.get();
        } catch (PlanningRefusedException e) {
            return refused(e.refusal());
        }
    }

    static PlanningRefusedException required(String field) {
        return PlanningRefusedException.invalid(field + " is required", field);
    }
}
