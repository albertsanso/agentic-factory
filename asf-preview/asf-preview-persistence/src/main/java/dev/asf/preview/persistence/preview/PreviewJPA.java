package dev.asf.preview.persistence.preview;

import dev.asf.preview.core.domain.model.PreviewState;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Row of {@code preview.preview}. The claim of the sweep is no part of it, and only plain SQL writes it. */
@Entity
@Table(name = "preview", schema = "preview")
class PreviewJPA {

    @Id
    @Column(name = "id")
    UUID id;

    @Column(name = "work_item_id", nullable = false, updatable = false)
    UUID workItemId;

    @Column(name = "repository", nullable = false, updatable = false)
    String repository;

    @Column(name = "started_by", nullable = false, updatable = false)
    String startedBy;

    @Column(name = "started_at", nullable = false, updatable = false)
    Instant startedAt;

    @Column(name = "ends_at", nullable = false, updatable = false)
    Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    PreviewState state;

    @Column(name = "reason")
    String reason;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "generation", schema = "preview", joinColumns = @JoinColumn(name = "preview_id"))
    @OrderBy("number")
    List<GenerationJPA> generations = new ArrayList<>();
}
