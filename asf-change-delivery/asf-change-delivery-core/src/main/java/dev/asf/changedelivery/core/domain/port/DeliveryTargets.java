package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.DeliveryTarget;
import java.util.Optional;

/** The repositories that end with a pull request. */
public interface DeliveryTargets {

    /** Empty for a repository that ends with the patch. */
    Optional<DeliveryTarget> find(String repository);
}
