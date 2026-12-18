package dev.asf.knowledge.persistence.artifacttype;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
record ArtifactTypeKey(@Column(name = "type") String type, @Column(name = "version") String version)
        implements Serializable {}
