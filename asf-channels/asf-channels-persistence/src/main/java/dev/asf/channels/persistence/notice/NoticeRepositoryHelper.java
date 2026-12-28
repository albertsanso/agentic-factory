package dev.asf.channels.persistence.notice;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface NoticeRepositoryHelper extends JpaRepository<NoticeJPA, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from NoticeJPA n where n.id = :id")
    Optional<NoticeJPA> findByIdForUpdate(UUID id);
}
