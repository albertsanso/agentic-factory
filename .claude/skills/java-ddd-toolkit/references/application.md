# Application layer and entry points

- [Packages](#packages)
- [Commands and their handlers](#commands-and-their-handlers)
- [Queries and their handlers](#queries-and-their-handlers)
- [Outcomes and errors](#outcomes-and-errors)
- [Publishing events](#publishing-events)
- [Subscribers](#subscribers)
- [Entry points](#entry-points)
- [Published api interfaces](#published-api-interfaces)
- [Check the access rule](#check-the-access-rule)
- [Tests](#tests)

## Packages

Commands, queries and their handlers go in the `application` subpackage of the `-core` module, with one subpackage per use case holding exactly one message and its handler. A use case is named after its message without the `Command` or `Query` suffix, in lower case.

```text
com.example
├── application
│   ├── renameclub         RenameClubCommand, RenameClubCommandHandler
│   └── findclubbyid       FindClubByIdQuery, FindClubByIdQueryHandler
│       └── dto            ClubView
└── domain                 aggregates, repository interfaces, domain services
```

`com.example` stands for the base package of the module (`dev.acme.billing.core` in `billing-core` gives `dev.acme.billing.core.application.renameclub`). Handler tests sit in the package of their use case.

What a use case calls from another package has to be `public`. Make public only what a handler needs; the access rule, not Java visibility, is what keeps adapters off the domain.

## Commands and their handlers

One command per use case, immutable, carrying only what the use case needs.

```java
package com.example.application.renameclub;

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
package com.example.application.renameclub;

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
        return DomainCommandResponse.successResponse(club.getId());
    }
}
```

Answer with an id, a value or a read model, never the aggregate: the caller is an adapter and must not be able to call its behaviour. A command may return data that only exists because of the change, such as the job it just claimed.

The bus finds the message type from the first type argument of the handler's direct superclass. So extend `DomainCommandHandler<YourCommand>` directly with the concrete class, and do not subclass a concrete handler (registration fails with `ClassCastException`). Spring's `@Transactional` proxy is fine.

## Queries and their handlers

```java
package com.example.application.findclubbyid;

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
package com.example.application.findclubbyid.dto;

import com.example.domain.club.model.Club;

import java.util.UUID;

public record ClubView(UUID id, String name) {
    public static ClubView from(Club club) {
        return new ClubView(club.getId(), club.getName());
    }
}
```

```java
package com.example.application.findclubbyid;

import com.example.application.findclubbyid.dto.ClubView;
import com.example.domain.club.repository.ClubRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindClubByIdQueryHandler extends DomainQueryHandler<FindClubByIdQuery, ClubView> {
    private final ClubRepository clubRepository;

    public FindClubByIdQueryHandler(ClubRepository clubRepository) {
        this.clubRepository = clubRepository;
    }

    @Override
    public DomainQueryResponse<ClubView> handle(FindClubByIdQuery query) {
        return clubRepository.findClubById(query.getClubId())
                .map(ClubView::from)
                .map(DomainQueryResponse::sucessResponse)   // the library spells it "sucess"
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
```

A query changes nothing. It returns a read model (records in the `dto` subpackage of the use case), never an aggregate. When the answer combines several aggregates, build one read model for that screen.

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
package com.example.application.renameclub;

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

An entry point is any inbound adapter: a controller, MCP endpoint, CLI, job, workflow step or implementation of a published api interface. It turns input into a message, pushes it, and turns the response into its own format. The buses are its only dependencies on the domain: no application or domain services, handlers, aggregates or repositories, not even for a read that seems too small for a query.

```java
DomainQueryResponse<ClubView> response = queryBus.push(new FindClubByIdQuery(id));
return response.isSuccess()
        ? ResponseEntity.ok(ClubDto.from(response.getResponse()))
        : notFound("Club not found: " + id);
```

- `push` is generic and unchecked: the compiler accepts any `DomainQueryResponse<X>`. Copy the result type from the handler's declaration.
- `DomainCommandResponse.getResponse()` is an `Object`; cast to what the handler returns.
- Map `IllegalArgumentException` to "bad request", and a failed response to "not found" or "conflict" as fits.
- Expose the adapter's own DTOs, so that a change to a read model does not change the public format unnoticed.

## Published api interfaces

When other contexts call this one through an interface in an `-api` module, the interface is a contract and its in-process implementation is an inbound adapter. Let that adapter push to the buses. If an application service in `-core` implements the interface, every caller of the interface reaches the domain around the buses.

```java
public interface ClubApi {              // -api: only its own types, knows nothing of -core
    Optional<ClubInfo> find(UUID id);

    void rename(UUID id, String newName);
}
```

```java
public class ClubApiAdapter implements ClubApi {    // inbound adapter: not in -api, not in -core
    private final CommandBus commandBus;
    private final QueryBus queryBus;

    public ClubApiAdapter(CommandBus commandBus, QueryBus queryBus) {
        this.commandBus = commandBus;
        this.queryBus = queryBus;
    }

    @Override
    public Optional<ClubInfo> find(UUID id) {
        DomainQueryResponse<ClubView> response = queryBus.push(new FindClubByIdQuery(id));
        return response.isSuccess()
                ? Optional.of(new ClubInfo(response.getResponse().id(), response.getResponse().name()))
                : Optional.empty();
    }

    @Override
    public void rename(UUID id, String newName) {
        DomainCommandResponse response = commandBus.push(new RenameClubCommand(id, newName));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }
}
```

- Do not put the implementation in `-api`: that makes `-api` depend on `-core`, and every context that uses the contract gets this domain with it.
- `-core` owns its types. An enum or value that both sides need exists in `-core` and, as a DTO, in `-api`; the adapter maps between them. Typed ids in a shared kernel are fine.
- The buses are in memory. A caller in another process uses the `-client` of the `-api`, which calls the REST adapter, which pushes to the bus in the process that hosts the domain. Commands and queries never cross a process.
- A controller of the same context pushes to the buses itself instead of going through its own `-api` interface.
- Always check `isSuccess()`: a failed command is a return value, and ignoring it loses the failure.

## Check the access rule

Maven only sees modules, so it cannot stop an adapter that depends on `-core` from using a service. List what each inbound adapter imports from it, and what `-core` takes from its own `-api`:

```bash
grep -rhoE --include='*.java' 'import [a-z0-9_.]+\.core\.[A-Za-z0-9_.]+' <inbound adapter>/src/main | sort -u
grep -rnE --include='*.java' 'implements .*Api\b|import [a-z0-9_.]+\.<own context>\.api\.' <core module>/src/main
```

Adapt the package names. The first list may hold only commands, queries and what they carry; the second must be empty. If the project uses ArchUnit, write the rule as a test instead.

## Tests

Instantiate the handler with mocked repository interfaces (and a mocked `EventBus` when it publishes). Assert the response, what was saved, and what was published.
