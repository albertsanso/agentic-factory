package dev.asf.preview.core;

import java.time.Instant;

/**
 * What people see of the latest preview of a work item. {@code version} is what answers, or what is starting;
 * {@code next} a newer version that starts while {@code version} answers. {@code output} is data of generated code.
 */
public record PreviewDetails(
        String state,
        String startedBy,
        Instant startedAt,
        Instant endsAt,
        String version,
        String next,
        String reason,
        String output,
        String address) {}
