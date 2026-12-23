package dev.asf.changedelivery.core;

import dev.asf.platform.kernel.WorkItemId;

/** Where people reach the factory, for the links that it writes. {@code publicUrl} is null if that is not known. */
public record FactoryAddress(String publicUrl, boolean servesPortal) {

    public FactoryAddress {
        publicUrl = publicUrl == null || publicUrl.isBlank() ? null : publicUrl.strip().replaceAll("/+$", "");
    }

    /** The page of the work item in the portal, or without a portal its address in the API; null for none. */
    public String of(WorkItemId workItem) {
        return publicUrl == null
                ? null
                : publicUrl + (servesPortal ? "/portal/work-items/" : "/work-items/") + workItem;
    }
}
