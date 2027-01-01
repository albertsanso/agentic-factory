package dev.asf.issuetracking.core;

import dev.asf.platform.kernel.WorkItemId;

/** Where people reach the portal, for the links in issues. */
public record PortalAddress(String publicUrl) {

    public PortalAddress {
        publicUrl = publicUrl == null ? "" : publicUrl.strip().replaceAll("/+$", "");
    }

    public String of(WorkItemId workItem) {
        return publicUrl + "/portal/work-items/" + workItem;
    }

    public String newIntent() {
        return publicUrl + "/portal/new";
    }
}
