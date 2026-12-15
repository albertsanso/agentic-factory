package dev.asf.changedelivery.persistence.changeset;

import dev.asf.changedelivery.api.DeliveryFailed;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.changedelivery.core.domain.event.DeliveryFailedEvent;
import dev.asf.changedelivery.core.domain.event.PullRequestOpenedEvent;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every method but {@code exclusively} runs in a transaction of its own, also while {@code exclusively} holds
 * its lock: the long delivery then keeps a lock, not a row, and reads see what other calls committed.
 */
@Repository
public class ChangeSetRepositoryJpa implements ChangeSetRepository {

    private final ChangeSetRepositoryHelper changeSets;
    private final Outbox outbox;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    ChangeSetRepositoryJpa(
            ChangeSetRepositoryHelper changeSets,
            Outbox outbox,
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager) {
        this.changeSets = changeSets;
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * An advisory lock of the database, held by a transaction that does nothing else. The platform releases it
     * if the process dies.
     */
    @Override
    public <T> T exclusively(WorkItemId workItemId, Supplier<T> work) {
        return transaction.execute(_ -> {
            jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                    .param("key", "change_delivery:" + workItemId)
                    .query()
                    .singleRow();
            return work.get();
        });
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ChangeSet> find(WorkItemId workItemId) {
        return changeSets.findById(workItemId.value()).map(ChangeSetRepositoryJpa::toDomain);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ChangeSet insertIfAbsent(ChangeSet changeSet) {
        changeSets.insertIfAbsent(
                changeSet.workItemId().value(),
                changeSet.runId().value(),
                changeSet.repository(),
                changeSet.baseCommit(),
                changeSet.digest(),
                changeSet.branch(),
                changeSet.status().name(),
                changeSet.createdAt());
        return changeSets.findById(changeSet.workItemId().value()).map(ChangeSetRepositoryJpa::toDomain).orElseThrow();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean update(WorkItemId workItemId, Consumer<ChangeSet> change) {
        var row = changeSets.findByIdForUpdate(workItemId.value());
        row.ifPresent(jpa -> {
            var changeSet = toDomain(jpa);
            change.accept(changeSet);
            // What the delivery was created with stays.
            jpa.runId = changeSet.runId().value();
            jpa.commit = changeSet.commit();
            jpa.number = changeSet.number();
            jpa.url = changeSet.url();
            jpa.status = changeSet.status();
            jpa.reason = changeSet.reason();
            changeSet.getEvents().stream().map(ChangeSetRepositoryJpa::published).forEach(outbox::append);
        });
        return row.isPresent();
    }

    private static ChangeSet toDomain(ChangeSetJPA jpa) {
        return ChangeSet.createExisting(
                new WorkItemId(jpa.workItemId),
                new RunId(jpa.runId),
                jpa.repository,
                jpa.baseCommit,
                jpa.digest,
                jpa.branch,
                jpa.commit,
                jpa.number,
                jpa.url,
                jpa.status,
                jpa.reason,
                jpa.createdAt);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case PullRequestOpenedEvent e -> new PullRequestOpened(e.workItemId(), e.runId(), e.number(), e.url());
            case DeliveryFailedEvent e -> new DeliveryFailed(e.workItemId(), e.runId(), e.reason());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
