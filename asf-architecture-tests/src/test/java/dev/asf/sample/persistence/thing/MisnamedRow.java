package dev.asf.sample.persistence.thing;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A JPA entity without the suffix. */
@Entity
public class MisnamedRow {
    @Id
    private String id;
}
