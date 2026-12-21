package dev.asf.quality.core.domain.model;

/** How many of the lines that could run did. */
public record LineCount(long covered, long total) {

    public LineCount plus(LineCount other) {
        return new LineCount(covered + other.covered, total + other.total);
    }

    /** In percent, or 100 if nothing could run. */
    public double percent() {
        return total == 0 ? 100 : 100.0 * covered / total;
    }
}
