package dev.asf.execution.core;

import java.time.Duration;

/**
 * What previews need: the image of the door, the only way to an application, or null if none is configured, and the
 * longest that such a sandbox may live.
 */
public record Previews(String doorImage, Duration maxLifetime) {

    public static final Previews NONE = new Previews(null, Duration.ofHours(24));
}
