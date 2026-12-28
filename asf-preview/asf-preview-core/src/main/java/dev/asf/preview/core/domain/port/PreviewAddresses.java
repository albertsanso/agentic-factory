package dev.asf.preview.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/** Where previews are reached. */
public interface PreviewAddresses {

    /** The address of the preview of a work item, or empty if none is configured. */
    Optional<String> of(WorkItemId workItemId);
}
