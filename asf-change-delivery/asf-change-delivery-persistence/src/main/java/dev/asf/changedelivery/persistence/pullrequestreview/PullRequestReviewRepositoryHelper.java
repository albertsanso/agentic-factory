package dev.asf.changedelivery.persistence.pullrequestreview;

import dev.asf.changedelivery.core.domain.model.ReviewState;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface PullRequestReviewRepositoryHelper extends JpaRepository<PullRequestReviewJPA, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PullRequestReviewJPA r where r.workItemId = :id")
    Optional<PullRequestReviewJPA> findByIdForUpdate(UUID id);

    Optional<PullRequestReviewJPA> findFirstByGithubAndNumberAndStateOrderByCreatedAtDesc(
            String github, int number, ReviewState state);
}
