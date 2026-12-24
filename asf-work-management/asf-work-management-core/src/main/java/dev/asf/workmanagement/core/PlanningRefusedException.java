package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.PlanningRefusal.Reason;
import java.util.function.Supplier;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Leaves the transaction, so that a refusal stores nothing. It extends neither {@code IllegalStateException} nor
 * {@code IllegalArgumentException}, which Spring translates on the way out of a repository.
 */
public class PlanningRefusedException extends RuntimeException {

    private final transient PlanningRefusal refusal;

    private PlanningRefusedException(Reason reason, String message, String subject) {
        super(message);
        this.refusal = new PlanningRefusal(reason, message, subject);
    }

    public static PlanningRefusedException of(PlanningRefusal refusal) {
        return new PlanningRefusedException(refusal.reason(), refusal.message(), refusal.subject());
    }

    public static PlanningRefusedException invalid(String message, String subject) {
        return new PlanningRefusedException(Reason.INVALID, message, subject);
    }

    public static PlanningRefusedException conflict(String message, String subject) {
        return new PlanningRefusedException(Reason.CONFLICT, message, subject);
    }

    public static PlanningRefusedException forbidden(String message) {
        return new PlanningRefusedException(Reason.FORBIDDEN, message, null);
    }

    public static PlanningRefusedException unknown(String message) {
        return new PlanningRefusedException(Reason.UNKNOWN, message, null);
    }

    public static PlanningRefusedException unavailable(String message) {
        return new PlanningRefusedException(Reason.UNAVAILABLE, message, null);
    }

    public PlanningRefusal refusal() {
        return refusal;
    }

    /** What a handler answers with: the result of {@code work}, or why it was refused. */
    public static DomainCommandResponse answer(Supplier<?> work) {
        try {
            return DomainCommandResponse.successResponse(work.get());
        } catch (PlanningRefusedException e) {
            return DomainCommandResponse.failResponse(e.refusal());
        }
    }
}
