package dev.asf.governance.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * A change with the tier and the approver roles that a policy is meant to give it. {@code lines} is the number of
 * changed lines of all {@code files} together.
 */
public record PolicyExample(String name, List<String> files, int lines, RiskTier tier, Set<String> approvals) {

    public PolicyExample {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("An example needs a name");
        }
        files = List.copyOf(files);
        if (files.isEmpty()) {
            throw new IllegalArgumentException("Example '%s' needs files".formatted(name));
        }
        if (lines < 1) {
            throw new IllegalArgumentException("Example '%s' needs at least one line".formatted(name));
        }
        Objects.requireNonNull(tier, "tier must not be null");
        approvals = Set.copyOf(approvals);
    }

    /** The change as an assessment sees it: ordinary files, with all lines added to the first one. */
    public List<AssessedFile> change() {
        return IntStream.range(0, files.size())
                .mapToObj(i -> new AssessedFile(files.get(i), false, false, true, i == 0 ? lines : 0, 0))
                .toList();
    }
}
