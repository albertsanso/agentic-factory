package dev.asf.workmanagement.persistence.intent;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntentRepositoryHelper extends JpaRepository<IntentJPA, UUID> {}
