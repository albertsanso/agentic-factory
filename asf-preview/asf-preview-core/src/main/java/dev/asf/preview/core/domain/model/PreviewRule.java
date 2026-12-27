package dev.asf.preview.core.domain.model;

import java.time.Duration;
import java.util.List;

/** How the application of a repository is built, if it needs to be ({@code build} is empty otherwise), and started. */
public record PreviewRule(List<String> build, List<String> start, int port, String ready, Duration startTimeout) {

    public PreviewRule {
        build = List.copyOf(build);
        start = List.copyOf(start);
    }
}
