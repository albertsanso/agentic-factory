package dev.asf.governance.core;

/**
 * The types of the entries of the journal that figures about work rest on. The control plane names an entry after its
 * event, and a test there holds these names to it.
 */
public final class JournalTypes {

    public static final String DONE = "WorkItemDone";
    public static final String CANCELLED = "WorkItemCancelled";
    public static final String BLOCKED = "WorkItemBlocked";
    public static final String REWORK_ROUND = "ReworkRoundStarted";

    private JournalTypes() {}
}
