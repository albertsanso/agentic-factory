package dev.asf.workmanagement.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface IntentRepositoryHelper extends JpaRepository<IntentJPA, UUID> {}
