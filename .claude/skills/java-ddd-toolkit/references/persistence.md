# JPA persistence adapter

A separate module that depends on the domain module and implements its repository interfaces. The domain never depends on it.

```text
<persistence base package>.<entity>   XJPA, XJPAToXMapper, XToXJPAMapper, XRepositoryHelper (Spring Data), XRepositoryJpa
```

Group by entity, not by kind: everything that stores one domain entity is in a package named after that entity, in lower case (`Club` gives `dev.acme.billing.persistence.club`, `WorkItem` gives `persistence.workitem`). That covers its JPA entities, mappers, Spring Data helper, repository implementation and any other helper of its own. There are no `model`, `mapper` or `impl` packages. An entity without a repository of its own still has its package: the repository of another entity that writes it imports its classes, which then have to be `public`.

## The four pieces

**Entity.** A data holder, separate from the aggregate, which may use Lombok's `@Getter @Setter @NoArgsConstructor @AllArgsConstructor`.

```java
@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "club", uniqueConstraints = @UniqueConstraint(name = "uk_club_name", columnNames = "name"))
public class ClubJPA {
    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;
}
```

**Mappers.** One per direction, null-safe. Loading uses `createExisting`, so no events are raised.

```java
@Component
public class ClubJPAToClubMapper implements Function<ClubJPA, Club> {
    @Override
    public Club apply(ClubJPA jpa) {
        return jpa == null ? null : Club.createExisting(jpa.getId(), jpa.getName());
    }
}
```

**Spring Data helper.** An implementation detail; nothing outside `impl` uses it.

```java
public interface ClubRepositoryHelper extends JpaRepository<ClubJPA, UUID> {
    Optional<ClubJPA> findByName(String name);
}
```

**Adapter.** Implements the domain interface with the helper and the mappers.

```java
@Transactional
@Component
@AllArgsConstructor
public class ClubRepositoryJpa implements ClubRepository {
    private final ClubRepositoryHelper helper;
    private final ClubJPAToClubMapper toDomain;
    private final ClubToClubJPAMapper toJpa;

    @Override
    public Optional<Club> findClubById(UUID id) {
        return helper.findById(id).map(toDomain);
    }

    @Override
    public void saveClub(Club club) {
        helper.save(toJpa.apply(club));
    }
    // ... the other methods of ClubRepository
}
```

## Rules

- `jakarta.persistence`, never `javax.persistence`.
- Ids come from the domain: `@Id private UUID id`, no generation.
- Name tables, columns, indexes and unique constraints explicitly, and record the schema where the project records it.
- `@Enumerated(EnumType.STRING)`; associations `LAZY`; collections initialised with `new ArrayList<>()`.
- Keep lazy associations out of `toString`, `equals` and `hashCode`.
- If the model and the schema differ, translate in the mapper. Do not bend the aggregate to suit the ORM.

## Transactions

Each adapter method is its own transaction. A handler that makes several writes is therefore not atomic. When it must be, make the whole use case one transaction: `jakarta.transaction.Transactional` on the handler (this adds a dependency to the domain module), or a `CommandBus` decorator in the runtime that runs `push` in a `TransactionTemplate`. Events published inside that transaction run before it commits.

## Tests

The module boots alone against H2, so mappings and constraints are tested without a runtime.

```java
@SpringBootApplication(scanBasePackages = "<base>")
@EnableJpaRepositories(basePackages = "<base>")
@EntityScan(basePackages = "<base>")
public class JpaTestApplication {
}
```

The scan also picks up the domain's services and handlers, so the test context needs the buses they use (see [wiring.md](wiring.md)), in test scope.

With `@SpringBootTest` and `@Transactional`, test save, find, update and delete through the domain interface, and that a constraint violation fails. Flush before asserting on a constraint. H2 differs from the production database; use Testcontainers where SQL or types matter.
