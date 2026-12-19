package dev.asf.controlplane;

import java.time.Duration;

/** How long after a work item ended its transcripts are kept. Always above zero. */
record TranscriptRetention(Duration value) {

    TranscriptRetention {
        if (value == null || !value.isPositive()) {
            throw new IllegalArgumentException("asf.transcripts.retention must be above zero: " + value);
        }
    }
}
