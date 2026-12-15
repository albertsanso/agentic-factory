package dev.asf.workmanagement.persistence.intent;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IntentRepositoryHelper extends JpaRepository<IntentJPA, UUID> {

    @Query("select i.requester from IntentJPA i where i.id = :id")
    Optional<String> findRequester(UUID id);
}
