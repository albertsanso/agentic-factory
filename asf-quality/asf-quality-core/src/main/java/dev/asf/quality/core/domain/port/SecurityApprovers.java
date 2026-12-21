package dev.asf.quality.core.domain.port;

/** Who may accept a finding, implemented by the runtime that knows its users. */
public interface SecurityApprovers {

    /** Whether the user has the approver role {@code security}. */
    boolean isSecurityApprover(String user);
}
