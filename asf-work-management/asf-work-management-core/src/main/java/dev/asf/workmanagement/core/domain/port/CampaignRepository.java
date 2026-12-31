package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.domain.model.Campaign;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface CampaignRepository extends CampaignBriefs {

    /**
     * Runs {@code work} in one transaction that holds the lock for all campaigns, so that no two of them decide about
     * the same limits at once. What is read inside is what the lock protects.
     */
    <T> T locked(Supplier<T> work);

    /** Stores a new or changed campaign and the events that it recorded. */
    void save(Campaign campaign);

    Optional<Campaign> find(UUID id);

    /** The newest first. */
    List<Campaign> findAll();
}
