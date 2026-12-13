# Application layer and entry points

- [Commands and their handlers](#commands-and-their-handlers)
- [Queries and their handlers](#queries-and-their-handlers)
- [Outcomes and errors](#outcomes-and-errors)
- [Publishing events](#publishing-events)
- [Subscribers](#subscribers)
- [Entry points](#entry-points)
- [Tests](#tests)

## Commands and their handlers

One command per use case, immutable, carrying only what the use case needs.

```java
package com.example.application.club.update;

import org.albertsanso.commons.command.DomainCommand;

import java.time.ZonedDateTime;
import java.util.UUID;

public class RenameClubCommand extends DomainCommand {
    private final UUID clubId;
    private final String newName;

    public RenameClubCommand(UUID clubId, String newName) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.clubId = clubId;
        this.newName = newName;
    }

    public UUID getClubId() {
        return clubId;
    }

    public String getNewName() {
        return newName;
    }
}
```

The handler loads, asks the aggregate to act, saves, then publishes. Rules belong in the aggregate or a domain service, not here.

```java
package com.example.application.club.update;

import com.example.domain.club.model.Club;
import com.example.domain.club.repository.ClubRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.albertsanso.commons.event.DomainEvent;
import org.albertsanso.commons.event.EventBus;

public class RenameClubCommandHandler extends DomainCommandHandler<RenameClubCommand> {
    private final ClubRepository clubRepository;
    private final EventBus eventBus;

    public RenameClubCommandHandler(ClubRepository clubRepository, EventBus eventBus) {
        this.clubRepository = clubRepository;
        this.eventBus = eventBus;
    }

    @Override
    public DomainCommandResponse handle(RenameClubCommand command) {
        Club club = clubRepository.findClubById(command.getClubId()).orElse(null);
        if (club == null) {
            return DomainCommandResponse.failResponse("Club not found: " + command.getClubId());
        }
        club.rename(command.getNewName());
        clubRepository.saveClub(club);
        club.getEvents().stream()
                .filter(DomainEvent.class::isInstance)
                .map(DomainEvent.class::cast)
                .forEach(eventBus::publish);
        return DomainCommandResponse.successResponse(club);
    }
}
```

The bus finds the message type from the first type argument of the handler's direct superclass. So extend `DomainCommandHandler<YourCommand>` directly with the concrete class, and do not subclass a concrete handler (registration fails with `ClassCastException`). Spring's `@Transactional` proxy is fine.

## Queries and their handlers

```java
package com.example.application.club.find;

import org.albertsanso.commons.query.DomainQuery;

import java.time.ZonedDateTime;
import java.util.UUID;

public class FindClubByIdQuery extends DomainQuery {
    private final UUID clubId;

    public FindClubByIdQuery(UUID clubId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.clubId = clubId;
    }

    public UUID getClubId() {
        return clubId;
    }
}
```

```java
package com.example.application.club.find;

import com.example.domain.club.model.Club;
import com.example.domain.club.repository.ClubRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindClubByIdQueryHandler extends DomainQueryHandler<FindClubByIdQuery, Club> {
    private final ClubRepository clubRepository;

    public FindClubByIdQueryHandler(ClubRepository clubRepository) {
        this.clubRepository = clubRepository;
    }

    @Override
    public DomainQueryResponse<Club> handle(FindClubByIdQuery query) {
        return clubRepository.findClubById(query.getClubId())
                .map(DomainQueryResponse::sucessResponse)   // the library spells it "sucess"
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
```

A query changes nothing. When the answer combines several aggregates, return a read model (records in `find/dto`) built for that screen instead of handing out aggregates.

## Outcomes and errors

| Situation | Do |
| --- | --- |
| Expected business outcome: not found, not allowed now | `failResponse(reason)` |
| Invalid input that breaks an invariant | Let the `IllegalArgumentException` propagate |
| Infrastructure failure | Let it propagate; do not turn it into a response |

For a single item that may be absent, choose one of `failResponse(null)` or a successful `Optional<T>` per handler. The caller has to match it exactly.

## Publishing events

Publish after the save succeeds, so that no subscriber acts on a change that did not happen. An aggregate only records events; if the handler does not publish them, nothing happens and nothing complains. `getEvents()` is never cleared, so publish once per loaded instance, as the last step.

## Subscribers

```java
package com.example.application.club.update;

import com.example.domain.club.event.ClubRenamedEvent;
import org.albertsanso.commons.event.DomainEventSubscriber;

import java.util.logging.Level;
import java.util.logging.Logger;

public class ClubRenamedEventSubscriber extends DomainEventSubscriber<ClubRenamedEvent> {
    private static final Logger LOGGER = Logger.getLogger(ClubRenamedEventSubscriber.class.getName());

    @Override
    public void handle(ClubRenamedEvent event) {
        try {
            LOGGER.info(() -> "Club " + event.getClubId() + " is now " + event.getNewName());
        } catch (RuntimeException exception) {
            LOGGER.log(Level.SEVERE, "Could not react to the rename of " + event.getClubId(), exception);
        }
    }
}
```

The bus runs subscribers on the caller's thread, inside `publish`. The `try` block above is for a side effect that must not fail a change already saved, such as an audit record: log it with enough to repair it. If the side effect is part of the use case, let it throw. The bus is in memory, so an event is lost if the process dies; use a persistent outbox when that is not acceptable.

## Entry points

A controller, CLI or job turns input into a message, pushes it, and turns the response into its own format. It does not call repositories.

```java
DomainQueryResponse<Club> response = queryBus.push(new FindClubByIdQuery(id));
return response.isSuccess()
        ? ResponseEntity.ok(ClubDto.from(response.getResponse()))
        : notFound("Club not found: " + id);
```

- `push` is generic and unchecked: the compiler accepts any `DomainQueryResponse<X>`. Copy the result type from the handler's declaration.
- `DomainCommandResponse.getResponse()` is an `Object`; cast to what the handler returns.
- Map `IllegalArgumentException` to "bad request", and a failed response to "not found" or "conflict" as fits.
- Expose DTOs, never aggregates.

## Tests

Instantiate the handler with mocked repository interfaces (and a mocked `EventBus` when it publishes). Assert the response, what was saved, and what was published.
