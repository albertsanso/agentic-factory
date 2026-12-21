package dev.asf.sample.core;

import dev.asf.other.core.OtherInternal;

/** A core using the internals of another context. */
public record UsesOtherCore(OtherInternal internal) {}
