package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.platform.github.GitHubRefused;
import dev.asf.platform.github.GitHubUnavailable;
import java.util.function.Supplier;

/** The failures of the platform module in the words of change delivery. */
final class Translation {

    private Translation() {}

    static <T> T of(Supplier<T> call) {
        try {
            return call.get();
        } catch (GitHubRefused | GitHubUnavailable e) {
            throw of(e);
        }
    }

    static RuntimeException of(RuntimeException e) {
        return switch (e) {
            case GitHubRefused refused -> new DeliveryRefused(refused.getMessage());
            case GitHubUnavailable unavailable ->
                new TransientDeliveryException(unavailable.getMessage(), unavailable.getCause());
            default -> e;
        };
    }
}
