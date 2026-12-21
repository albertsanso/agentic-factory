package dev.asf.sample.rest;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A JPA entity outside persistence. */
@Entity
public class StrayJPA {
    @Id
    private String id;
}
