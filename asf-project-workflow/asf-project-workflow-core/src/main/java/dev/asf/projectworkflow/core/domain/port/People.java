package dev.asf.projectworkflow.core.domain.port;

import dev.asf.projectworkflow.core.domain.model.Person;
import java.util.List;
import java.util.Optional;

/** The users of the factory, whom projects name. */
public interface People {

    Optional<Person> find(String name);

    /** In alphabetical order. */
    List<Person> all();
}
