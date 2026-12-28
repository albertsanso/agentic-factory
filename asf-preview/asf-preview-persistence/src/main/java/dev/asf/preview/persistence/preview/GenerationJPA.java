package dev.asf.preview.persistence.preview;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Row of {@code preview.generation}. */
@Embeddable
class GenerationJPA {

    @Column(name = "number", nullable = false)
    int number;

    @Column(name = "digest")
    String digest;

    @Column(name = "head")
    String head;

    @Column(name = "ready", nullable = false)
    boolean ready;

    @Column(name = "removal", nullable = false)
    boolean removal;

    @Column(name = "removed", nullable = false)
    boolean removed;

    @Column(name = "output")
    String output;
}
