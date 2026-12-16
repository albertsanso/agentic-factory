package dev.asf.workmanagement.core.application.countworkitems;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** How many work items have each status. Answers with a {@code Map<WorkItemStatus, Long>}. */
public class CountWorkItemsQuery extends DomainQuery {

    public CountWorkItemsQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
