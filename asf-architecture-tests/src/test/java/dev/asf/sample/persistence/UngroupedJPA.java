package dev.asf.sample.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Directly in the base package. */
@Entity
public class UngroupedJPA {
    @Id
    private String id;
}
