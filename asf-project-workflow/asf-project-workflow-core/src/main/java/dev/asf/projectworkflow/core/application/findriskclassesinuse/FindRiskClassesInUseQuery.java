package dev.asf.projectworkflow.core.application.findriskclassesinuse;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the risk classes that projects have. */
public class FindRiskClassesInUseQuery extends DomainQuery {

    public FindRiskClassesInUseQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
