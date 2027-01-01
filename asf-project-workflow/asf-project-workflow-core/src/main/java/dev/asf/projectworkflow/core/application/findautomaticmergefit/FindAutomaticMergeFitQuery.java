package dev.asf.projectworkflow.core.application.findautomaticmergefit;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with what this version lacks for a change of {@code tier} to merge without a person, in words. */
public class FindAutomaticMergeFitQuery extends DomainQuery {

    private final WorkflowRef ref;
    private final int tier;

    public FindAutomaticMergeFitQuery(WorkflowRef ref, int tier) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.ref = ref;
        this.tier = tier;
    }

    public WorkflowRef ref() {
        return ref;
    }

    public int tier() {
        return tier;
    }
}
