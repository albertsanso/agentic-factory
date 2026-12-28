package dev.asf.changedelivery.core.application.findrepeatingdiagnoses;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the work items of the diagnoses that wait for a repetition of their build. */
public class FindRepeatingDiagnosesQuery extends DomainQuery {

    public FindRepeatingDiagnosesQuery() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
