package dev.asf.quality.core.domain.model;

import java.time.Duration;
import java.util.List;

/**
 * How a repository's application is built, started and tested as a whole. {@code build} is empty if there is nothing to
 * build; the application listens on {@code port} and is ready once {@code ready} answers below 400.
 */
public record EndToEndRule(
        List<String> build, List<String> start, int port, String ready, Duration startTimeout, List<String> tests) {

    public EndToEndRule {
        build = List.copyOf(build);
        start = List.copyOf(start);
        tests = List.copyOf(tests);
    }
}
