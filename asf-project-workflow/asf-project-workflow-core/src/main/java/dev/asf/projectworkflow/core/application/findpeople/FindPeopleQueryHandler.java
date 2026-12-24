package dev.asf.projectworkflow.core.application.findpeople;

import dev.asf.projectworkflow.core.domain.model.Person;
import dev.asf.projectworkflow.core.domain.port.People;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPeopleQueryHandler extends DomainQueryHandler<FindPeopleQuery, List<Person>> {

    private final People people;

    public FindPeopleQueryHandler(People people) {
        this.people = people;
    }

    @Override
    public DomainQueryResponse<List<Person>> handle(FindPeopleQuery query) {
        return DomainQueryResponse.sucessResponse(people.all());
    }
}
