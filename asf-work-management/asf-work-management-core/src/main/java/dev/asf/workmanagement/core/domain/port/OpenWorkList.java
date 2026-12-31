package dev.asf.workmanagement.core.domain.port;

import dev.asf.workmanagement.core.OpenWork;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Reads the open work of a repository with its text, without loading the aggregates. */
public interface OpenWorkList {

    /**
     * What has neither ended nor is a review or a diagnosis. {@code projects} that are not there leave nothing out; an
     * empty set of them leaves out everything.
     */
    List<OpenWork> of(String repository, Optional<Set<String>> projects);
}
