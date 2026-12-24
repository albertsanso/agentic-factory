package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.port.Workspace.Agreed;
import dev.asf.changedelivery.core.domain.port.Workspace.Conflict;
import dev.asf.changedelivery.core.domain.port.Workspace.RedoneMerge;
import dev.asf.changedelivery.core.domain.port.Workspace.ResolvedFile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Judges a merge commit that a person made: whether it only brings in the base branch and keeps the change of the
 * branch as it was, or alters it.
 */
public final class ConflictResolution {

    /** The most pairs of lines that are compared in one conflict, about 3,000 lines on each side. */
    private static final long MAX_PAIRS = 10_000_000;

    private ConflictResolution() {}

    /** Throws if a conflict is too large to compare. */
    public static boolean keepsTheChange(RedoneMerge merge) {
        return merge.restAsMerged() && merge.resolved().stream().allMatch(ConflictResolution::keepsTheChange);
    }

    /**
     * Whether the lines are the merged parts in their order, with a resolution that keeps the change in place of each
     * conflict. Where a part ends is not always clear, as its lines may also occur in a resolution, so all places
     * that are possible so far are followed.
     */
    private static boolean keepsTheChange(ResolvedFile file) {
        var lines = file.lines();
        var parts = file.merged();
        var ends = new TreeSet<Integer>(List.of(0));
        for (var i = 0; i < parts.size(); i++) {
            var next = new TreeSet<Integer>();
            switch (parts.get(i)) {
                case Agreed agreed -> {
                    for (var start : ends) {
                        if (startsAt(lines, start, agreed.lines())) {
                            next.add(start + agreed.lines().size());
                        }
                    }
                }
                case Conflict conflict -> {
                    var rule = new Rule(conflict);
                    var following = i + 1 < parts.size() && parts.get(i + 1) instanceof Agreed agreed ? agreed : null;
                    for (var start : ends) {
                        var last = Math.min(lines.size(), start + rule.longest());
                        for (int end = start; end <= last; end++) {
                            var possible = following != null
                                    ? startsAt(lines, end, following.lines())
                                    : i + 1 < parts.size() || end == lines.size();
                            if (possible && !next.contains(end) && rule.keeps(lines.subList(start, end))) {
                                next.add(end);
                            }
                        }
                    }
                }
            }
            ends = next;
        }
        return ends.contains(lines.size());
    }

    private static boolean startsAt(List<String> lines, int start, List<String> part) {
        return start + part.size() <= lines.size() && lines.subList(start, start + part.size()).equals(part);
    }

    /** What a resolution of one conflict must look like to keep the change of the branch. */
    private static final class Rule {

        private final Conflict conflict;
        private final List<String> added;
        /** How often each line may occur: as in the branch, and as often again as the base branch added it. */
        private final Map<String, Integer> allowed = new HashMap<>();
        /** The branch only removed lines, and the base branch rewrote or removed some of them. */
        private final boolean onlyAsInTheBranch;

        Rule(Conflict conflict) {
            this.conflict = conflict;
            this.added = without(conflict.branch(), conflict.ancestor());
            conflict.branch().forEach(line -> allowed.merge(line, 1, Integer::sum));
            without(conflict.base(), conflict.ancestor()).forEach(line -> allowed.merge(line, 1, Integer::sum));
            var removed = without(conflict.ancestor(), conflict.branch());
            this.onlyAsInTheBranch = added.isEmpty() && !isWithin(removed, conflict.base());
        }

        int longest() {
            return conflict.branch().size() + conflict.base().size();
        }

        boolean keeps(List<String> resolution) {
            if (resolution.equals(conflict.branch())) {
                return true;
            }
            if (onlyAsInTheBranch || !isWithin(added, resolution)) {
                return false;
            }
            var left = new HashMap<>(allowed);
            return resolution.stream().allMatch(line -> left.merge(line, -1, Integer::sum) >= 0);
        }
    }

    /** Whether {@code all} has the lines of {@code some} in the same order, perhaps with others between them. */
    private static boolean isWithin(List<String> some, List<String> all) {
        var found = 0;
        for (var line : all) {
            if (found < some.size() && some.get(found).equals(line)) {
                found++;
            }
        }
        return found == some.size();
    }

    /** The lines of {@code lines} that are not in its longest common subsequence with {@code other}. */
    private static List<String> without(List<String> lines, List<String> other) {
        if ((long) lines.size() * other.size() > MAX_PAIRS) {
            throw new IllegalStateException("A conflict of " + lines.size() + " lines is too large to compare");
        }
        var common = new int[lines.size() + 1][other.size() + 1];
        for (var i = lines.size() - 1; i >= 0; i--) {
            for (var j = other.size() - 1; j >= 0; j--) {
                common[i][j] = lines.get(i).equals(other.get(j))
                        ? common[i + 1][j + 1] + 1
                        : Math.max(common[i + 1][j], common[i][j + 1]);
            }
        }
        var rest = new ArrayList<String>();
        var j = 0;
        for (var i = 0; i < lines.size(); i++) {
            while (j < other.size() && !lines.get(i).equals(other.get(j)) && common[i][j + 1] == common[i][j]) {
                j++;
            }
            if (j < other.size() && lines.get(i).equals(other.get(j))) {
                j++;
            } else {
                rest.add(lines.get(i));
            }
        }
        return rest;
    }
}
