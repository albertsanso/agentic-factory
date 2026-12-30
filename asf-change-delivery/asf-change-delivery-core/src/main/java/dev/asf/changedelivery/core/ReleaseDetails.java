package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.OpenPoint;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
import java.time.Instant;
import java.util.List;

/**
 * A release as people see it. {@code ranges} are the repositories that it holds or has still to read, and
 * {@code changes} is null in a list, and {@code draft} the latest draft of notes, if one was asked for.
 * {@code openPoints} what holds the sign-off of a draft. {@code signOff} is the submission that decides while the release
 * waits or is signed, and null otherwise. {@code leftOut} those of the project that are no part of it: without pull requests, or with nothing new.
 */
public record ReleaseDetails(
        String project,
        int number,
        String version,
        ReleaseState state,
        int revision,
        String createdBy,
        Instant createdAt,
        boolean reading,
        String notes,
        List<ReleaseRange> ranges,
        List<String> leftOut,
        List<Statement> statements,
        List<ReleaseItem> items,
        List<OpenPoint> openPoints,
        ReleaseSubmission signOff,
        List<ReleaseSubmission> submissions,
        ReleaseChanges changes,
        ReleaseDraftDetails draft) {}
