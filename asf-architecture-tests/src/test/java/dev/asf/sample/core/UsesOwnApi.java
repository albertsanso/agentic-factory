package dev.asf.sample.core;

import dev.asf.sample.api.OwnApi;

/** A core using its own api. */
public record UsesOwnApi(OwnApi api) {}
