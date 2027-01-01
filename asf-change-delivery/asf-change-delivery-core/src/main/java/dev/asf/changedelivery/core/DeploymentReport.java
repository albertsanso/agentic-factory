package dev.asf.changedelivery.core;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;

/** What a person or pipeline says of a deployment, checked. */
public final class DeploymentReport {

    /** For a clock of a pipeline that is ahead. */
    private static final Duration AHEAD = Duration.ofMinutes(5);

    private static final Pattern ADDRESS = Pattern.compile("https?://\\S{1,500}");

    private DeploymentReport() {}

    public static void check(Instant deployedAt, String url, Clock clock) {
        if (deployedAt == null || deployedAt.isAfter(clock.instant().plus(AHEAD))) {
            throw ReleaseRefusedException.invalid("A deployment says when it happened, which is not in the future");
        }
        if (url != null && !ADDRESS.matcher(url).matches()) {
            throw ReleaseRefusedException.invalid("The address of a deployment starts with http:// or https://");
        }
    }
}
