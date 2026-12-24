package dev.asf.changedelivery.core.application;

import dev.asf.platform.kernel.Patch;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.Workspace;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FakeWorkspace implements Workspace {

    record Updated(
            String baseCommit, Patch patch, String importedHead, String extraParent, String message, Instant date) {}

    final List<Patch> patches = new ArrayList<>();
    final List<String> bases = new ArrayList<>();
    final List<Instant> dates = new ArrayList<>();
    final List<Updated> updates = new ArrayList<>();
    final List<String> imports = new ArrayList<>();
    String refuse;
    boolean transientFailure;
    ImportedChange imported = new ImportedChange("merge-base-1", Patch.of("diff of people".getBytes()), false, List.of());
    /** What an update answers: the head, or null for a head that follows from the number of updates. */
    String updatedHead;
    String refuseUpdate;
    Runnable beforeUpdating = () -> {};

    @Override
    public synchronized String push(
            Credential credential,
            String repository,
            String baseCommit,
            Patch patch,
            String branch,
            String message,
            Instant date) {
        if (refuse != null) {
            throw new DeliveryRefused(refuse);
        }
        if (transientFailure) {
            throw new IllegalStateException("The platform is unavailable");
        }
        patches.add(patch);
        bases.add(baseCommit);
        dates.add(date);
        return "commit-" + patches.size();
    }

    @Override
    public ImportedChange importBranch(
            Credential credential, String repository, String head, String base, String mergeBase, boolean conflict) {
        imports.add(head + " " + base + " " + mergeBase + " " + conflict);
        if (transientFailure) {
            throw new IllegalStateException("The platform is unavailable");
        }
        return imported;
    }

    /** What redoing the merge with this ID finds; without an entry the workspace fails. */
    final Map<String, RedoneMerge> redone = new HashMap<>();
    final List<String> redoneMerges = new ArrayList<>();

    @Override
    public RedoneMerge redoMerge(
            Credential credential,
            String repository,
            String branchParent,
            String baseParent,
            String mergeBase,
            String merge) {
        redoneMerges.add(merge + ": " + branchParent + " " + baseParent + " " + mergeBase);
        if (!redone.containsKey(merge)) {
            throw new IllegalStateException("Git could not fetch " + merge);
        }
        return redone.get(merge);
    }

    @Override
    public Update update(
            Credential credential,
            String repository,
            String branch,
            String baseCommit,
            Patch patch,
            String importedHead,
            String extraParent,
            String message,
            Instant date) {
        beforeUpdating.run();
        if (refuseUpdate != null) {
            throw new DeliveryRefused(refuseUpdate);
        }
        updates.add(new Updated(baseCommit, patch, importedHead, extraParent, message, date));
        var head = updatedHead != null ? updatedHead : "update-" + updates.size();
        return new Update(head, List.of(head));
    }
}
