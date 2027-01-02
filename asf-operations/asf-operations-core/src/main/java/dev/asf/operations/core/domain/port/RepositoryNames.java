package dev.asf.operations.core.domain.port;

import java.util.Set;

/** The repositories that the factory works on. */
public interface RepositoryNames {

    /** Throws if they cannot be asked, so that the sender tries again. */
    Set<String> all();
}
