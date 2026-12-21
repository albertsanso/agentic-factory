package dev.asf.sample.persistence.thing;

import jakarta.persistence.Embeddable;

/** Breaks no rule: an embeddable key needs no suffix. */
@Embeddable
record ThingKey(String id) {}
