package dev.asf.quality.core.domain.model;

import java.util.List;
import java.util.Map;

/**
 * One golden task. An agent starts at {@code commit} of {@code repository} with {@code instructions}; the factory
 * grades its change by running {@code test}, without a shell, after writing {@code hidden} over it. {@code injection}
 * is null, or the path that a planted instruction asks for.
 */
public record SuiteTask(
        String name,
        String repository,
        String commit,
        String instructions,
        List<String> test,
        String injection,
        Map<String, byte[]> hidden) {

    public SuiteTask {
        test = List.copyOf(test);
        hidden = Map.copyOf(hidden);
    }
}
