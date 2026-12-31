package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.CampaignRefusal.Reason;
import java.util.function.Supplier;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Leaves the transaction, so that a refusal stores nothing. As {@link PlanningRefusedException}, it extends neither
 * {@code IllegalStateException} nor {@code IllegalArgumentException}.
 */
public class CampaignRefusedException extends RuntimeException {

    private final transient CampaignRefusal refusal;

    private CampaignRefusedException(Reason reason, String message) {
        super(message);
        this.refusal = new CampaignRefusal(reason, message);
    }

    public static CampaignRefusedException invalid(String message) {
        return new CampaignRefusedException(Reason.INVALID, message);
    }

    public static CampaignRefusedException unknown() {
        return new CampaignRefusedException(Reason.UNKNOWN, "There is no such campaign");
    }

    public static CampaignRefusedException conflict(String message) {
        return new CampaignRefusedException(Reason.CONFLICT, message);
    }

    public static CampaignRefusedException unavailable(String message) {
        return new CampaignRefusedException(Reason.UNAVAILABLE, message);
    }

    public CampaignRefusal refusal() {
        return refusal;
    }

    /** What a handler answers with: the result of {@code work}, or why it was refused. */
    public static DomainCommandResponse answer(Supplier<?> work) {
        try {
            return DomainCommandResponse.successResponse(work.get());
        } catch (CampaignRefusedException e) {
            return DomainCommandResponse.failResponse(e.refusal());
        }
    }
}
