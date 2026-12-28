package dev.asf.preview.core;

import java.time.Instant;

/**
 * What people see of the preview of a work item. {@code startable} says whether one can be asked for now: the repository
 * says how its application starts, previews have an address, and a change waits for approval or a pull request is open.
 * Without a preview, all else is null. {@code version} is what answers, or what is starting;
 * {@code next} a newer version that starts while {@code version} answers. {@code output} is data of generated code.
 */
public record PreviewDetails(
        boolean startable,
        String state,
        String startedBy,
        Instant startedAt,
        Instant endsAt,
        String version,
        String next,
        String reason,
        String output,
        String address) {}
