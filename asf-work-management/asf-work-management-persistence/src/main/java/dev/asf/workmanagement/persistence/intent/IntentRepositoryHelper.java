package dev.asf.workmanagement.persistence.intent;

import dev.asf.workmanagement.core.domain.model.IssueLink;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IntentRepositoryHelper extends JpaRepository<IntentJPA, UUID> {

    @Query("select i.requester from IntentJPA i where i.id = :id")
    Optional<String> findRequester(UUID id);

    @Query("select new dev.asf.workmanagement.core.domain.model.IssueLink("
            + "i.issueUrl, i.issueNumber, i.issueAccount, i.issueLabelledAt) "
            + "from IntentJPA i where i.id = :id and i.issueUrl is not null")
    Optional<IssueLink> findIssue(UUID id);
}
