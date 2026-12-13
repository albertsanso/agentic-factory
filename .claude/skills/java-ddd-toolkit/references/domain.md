# Domain layer

- [Layout](#layout)
- [Aggregates](#aggregates)
- [Value objects](#value-objects)
- [Domain events](#domain-events)
- [Repository interfaces](#repository-interfaces)
- [Domain services](#domain-services)
- [Tests](#tests)

## Layout

One module holds the model and the use cases, split by bounded context:

```text
<base>.domain.<context>.model        aggregates, value objects, enums
<base>.domain.<context>.event        domain events
<base>.domain.<context>.repository   repository interfaces
<base>.domain.<context>.service      domain services and their exceptions
<base>.domain.shared.model           values used by several contexts
<base>.domain.shared.port            other outbound interfaces
<base>.application.<context>.<verb>  commands, queries, handlers (create, find, delete, ...)
<base>.application.<context>.<verb>.dto   read models
```

In a Maven multi-module project, where one `-core` module holds one context, the same rule drops the `domain` and context segments: entities and value objects go in `<core base package>.model` (`dev.acme.billing.core.model`), next to the `application` subpackage.

Only entities, value objects and their enums and sealed types go in `model`. A type with identity or one defined by its values belongs there; a port, service, event, exception, utility with only static methods or read model does not.

What `model` calls in another package, such as an event factory, has to be `public`, and so does what other packages call on it.

## Aggregates

```java
package com.example.domain.club.model;

import com.example.domain.club.event.ClubCreatedEvent;
import com.example.domain.club.event.ClubRenamedEvent;
import org.albertsanso.commons.model.Entity;

import java.util.Objects;
import java.util.UUID;

public class Club extends Entity {
    private final UUID id;
    private String name;

    private Club(UUID id, String name) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.name = validName(name);
    }

    /** A club that did not exist before: new id, and it announces itself. */
    public static Club createNew(String name) {
        Club club = new Club(UUID.randomUUID(), name);
        club.publishEvent(ClubCreatedEvent.of(club.id, club.name));
        return club;
    }

    /** A club loaded from storage: no events. */
    public static Club createExisting(UUID id, String name) {
        return new Club(id, name);
    }

    public void rename(String newName) {
        String validated = validName(newName);
        if (!name.equals(validated)) {
            name = validated;
            publishEvent(ClubRenamedEvent.of(id, name));
        }
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    private static String validName(String name) {
        Objects.requireNonNull(name, "name must not be null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        return name;
    }
}
```

Why it looks like this:

- **Two factories.** `createNew` and `createExisting` keep loading from the database from raising "created" events again.
- **No setters.** Change happens through methods named for the business action, which check the rules and record an event. A call that changes nothing records nothing.
- **The constructor validates**, so an invalid instance cannot exist, however it was built.
- **Deletion is behaviour too**: a `delete()` method records the deleted event; the repository then removes the row.
- **State machines** name each transition (`startImporting()`, `finish(now)`), throw `IllegalStateException` on an illegal one, and take the time as a parameter so tests control it.
- Collections are copied in and returned unmodifiable.

`Entity` only keeps a list of events: `publishEvent` adds to it, `getEvents()` reads it, and nothing clears it. It provides no id, `equals` or `hashCode`. "Publish" here means "record"; a handler sends the events to the bus.

## Value objects

Use a record that validates in its compact constructor. A record cannot extend a class, and the library's `ValueObject` is empty, so there is nothing to lose by not using it.

```java
package com.example.domain.shared.model;

import java.time.Year;
import java.util.Objects;

public record Season(Year start, Year end) {
    public Season {
        Objects.requireNonNull(start);
        Objects.requireNonNull(end);
        if (!end.equals(start.plusYears(1))) {
            throw new IllegalArgumentException("A season spans exactly one year: %s-%s".formatted(start, end));
        }
    }

    public static Season of(int startYear) {
        Year start = Year.of(startYear);
        return new Season(start, start.plusYears(1));
    }
}
```

Use enums for closed sets.

## Domain events

Past tense, immutable, private constructor with a static `of`.

```java
package com.example.domain.club.event;

import org.albertsanso.commons.event.DomainEvent;

import java.time.ZonedDateTime;
import java.util.UUID;

public class ClubCreatedEvent extends DomainEvent {
    private final UUID clubId;
    private final String clubName;

    private ClubCreatedEvent(UUID clubId, String clubName) {
        super(ZonedDateTime.now(), clubId.toString());
        this.clubId = clubId;
        this.clubName = clubName;
    }

    public static ClubCreatedEvent of(UUID clubId, String clubName) {
        return new ClubCreatedEvent(clubId, clubName);
    }

    public UUID getClubId() {
        return clubId;
    }

    public String getClubName() {
        return clubName;
    }
}
```

```java
package com.example.domain.club.event;

import org.albertsanso.commons.event.DomainEvent;

import java.time.ZonedDateTime;
import java.util.UUID;

public class ClubRenamedEvent extends DomainEvent {
    private final UUID clubId;
    private final String newName;

    private ClubRenamedEvent(UUID clubId, String newName) {
        super(ZonedDateTime.now(), clubId.toString());
        this.clubId = clubId;
        this.newName = newName;
    }

    public static ClubRenamedEvent of(UUID clubId, String newName) {
        return new ClubRenamedEvent(clubId, newName);
    }

    public UUID getClubId() {
        return clubId;
    }

    public String getNewName() {
        return newName;
    }
}
```

The reference passes the aggregate's id as the event's `uuid`, so it does not identify one event. If something must deduplicate events, pass a random UUID and keep the aggregate id in its own field.

## Repository interfaces

In the domain, in domain types, one per aggregate.

```java
package com.example.domain.club.repository;

import com.example.domain.club.model.Club;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClubRepository {
    Optional<Club> findClubById(UUID id);

    Optional<Club> findClubByExactName(String name);

    List<Club> findAllClubs();

    void saveClub(Club club);

    void deleteClubById(UUID id);
}
```

`Optional` for one result, an empty list (never null) for none. The method name says how matching works (`ByExactName`).

## Domain services

For logic that needs a repository or spans aggregates and so does not belong on one of them: check, create, save.

```java
package com.example.domain.club.service;

import com.example.domain.club.model.Club;
import com.example.domain.club.repository.ClubRepository;

public class ClubCreationService {
    private final ClubRepository clubRepository;

    public ClubCreationService(ClubRepository clubRepository) {
        this.clubRepository = clubRepository;
    }

    public Club create(String name) {
        if (clubRepository.findClubByExactName(name).isPresent()) {
            throw new IllegalStateException("A club with this name already exists: " + name);
        }
        Club club = Club.createNew(name);
        clubRepository.saveClub(club);
        return club;
    }
}
```

Services and handlers are annotated so the runtime can find them; which annotation depends on the Spring version, see [wiring.md](wiring.md).

## Tests

Plain JUnit 5, no Spring. Cover each factory and behaviour method: the rules it rejects, the events it records, and that a no-op records none.
