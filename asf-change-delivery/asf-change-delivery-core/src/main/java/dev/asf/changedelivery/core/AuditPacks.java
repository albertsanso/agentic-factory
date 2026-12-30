package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.PackFile;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import java.util.List;

/** What is added to the pack of a submission after it was written. */
public final class AuditPacks {

    private AuditPacks() {}

    /** Adds {@code file} to the pack of the last submission, if that has one. */
    public static Runnable adding(AuditPackRepository packs, Release release, PackFile file) {
        var submission = release.submission().orElse(null);
        return () -> {
            if (submission != null && submission.auditPackId() != null) {
                packs.add(submission.auditPackId(), release.project(), release.number(), List.of(file));
            }
        };
    }
}
