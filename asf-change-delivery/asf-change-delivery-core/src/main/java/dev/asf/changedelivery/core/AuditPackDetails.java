package dev.asf.changedelivery.core;

import java.util.List;
import java.util.UUID;

/** The pack of the submission that decides about a release, with the names of its files. */
public record AuditPackDetails(UUID id, String version, List<String> files) {}
