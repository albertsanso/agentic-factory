package dev.asf.workmanagement.core.application.findworkitems;

import dev.asf.workmanagement.core.PageStart;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a {@code WorkItemPage} of what {@code user} has access to. A filter of null, or
 * without a project or status, leaves nothing out, and a {@code before} of null starts with the newest.
 */
public class FindWorkItemsQuery extends DomainQuery {

    public static final int MAX_LIMIT = 100;

    private final String user;
    private final Set<String> projects;
    private final String repository;
    private final String stage;
    private final Boolean started;
    private final Set<WorkItemStatus> statuses;
    private final PageStart before;
    private final int limit;

    public FindWorkItemsQuery(
            String user,
            Set<String> projects,
            String repository,
            String stage,
            Boolean started,
            Set<WorkItemStatus> statuses,
            PageStart before,
            int limit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be from 1 to " + MAX_LIMIT);
        }
        this.user = user;
        this.projects = Set.copyOf(projects);
        this.repository = repository;
        this.stage = stage;
        this.started = started;
        this.statuses = Set.copyOf(statuses);
        this.before = before;
        this.limit = limit;
    }

    public String user() {
        return user;
    }

    public Set<String> projects() {
        return projects;
    }

    public String repository() {
        return repository;
    }

    public String stage() {
        return stage;
    }

    /** False for work that has had no stage yet. */
    public Boolean started() {
        return started;
    }

    public Set<WorkItemStatus> statuses() {
        return statuses;
    }

    public PageStart before() {
        return before;
    }

    public int limit() {
        return limit;
    }
}
