package dev.asf.controlplane;

import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import java.time.Duration;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.env.Environment;

/** {@code asf.campaigns.*}: how campaigns move and search, and the limits that one gets if nobody names them. */
record CampaignSettings(
        Duration interval,
        Duration searchInterval,
        int searchParallelism,
        Duration searchLease,
        Duration searchRetryDelay,
        CampaignLimits defaultLimits) {

    static CampaignSettings read(Environment environment) {
        var interval = positive(environment, "asf.campaigns.interval");
        var searchInterval = positive(environment, "asf.campaigns.search-interval");
        var retryDelay = positive(environment, "asf.campaigns.search-retry-delay");
        var lease = positive(environment, "asf.campaigns.search-lease");
        // A search may take 10 minutes: a shorter lease would have it made twice.
        if (lease.compareTo(Duration.ofMinutes(10)) <= 0) {
            throw new IllegalStateException(
                    "asf.campaigns.search-lease must be longer than the 10 minutes of a search: " + lease);
        }
        var parallelism = atLeast(environment, "asf.campaigns.search-parallelism", 1);
        var limits = new int[] {
            atLeast(environment, "asf.campaigns.default-max-open-per-project", 1),
            atLeast(environment, "asf.campaigns.default-max-open", 1),
            atLeast(environment, "asf.campaigns.default-max-failed-percent", 0)
        };
        CampaignLimits defaults;
        try {
            defaults = new CampaignLimits(limits[0], limits[1], limits[2]);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("asf.campaigns.default-max-*: " + e.getMessage());
        }
        return new CampaignSettings(interval, searchInterval, parallelism, lease, retryDelay, defaults);
    }

    private static Duration positive(Environment environment, String name) {
        var value = DurationStyle.detectAndParse(environment.getRequiredProperty(name));
        if (!value.isPositive()) {
            throw new IllegalStateException(name + " must be above zero: " + value);
        }
        return value;
    }

    private static int atLeast(Environment environment, String name, int minimum) {
        var value = environment.getRequiredProperty(name, Integer.class);
        if (value < minimum) {
            throw new IllegalStateException(name + " must be at least " + minimum + ": " + value);
        }
        return value;
    }
}
