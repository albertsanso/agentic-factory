package dev.asf.preview.core;

import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.preview.core.domain.model.Generation;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.PreviewRules;
import dev.asf.workmanagement.api.WorkItemApi;
import java.io.IOException;
import java.lang.System.Logger.Level;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * What the sweep does with one claimed preview. Each step stores what it did before the next one, and every step can
 * be repeated, so a factory that stops on the way loses nothing. The work item is looked at as well as the events, so
 * an event that arrived before the preview existed loses nothing either.
 */
public class PreviewAdvance {

    private static final System.Logger LOG = System.getLogger(PreviewAdvance.class.getName());
    /** A sandbox that is lost is noticed within two minutes. */
    static final Duration INTERVAL = Duration.ofSeconds(30);

    private final PreviewRepository previews;
    private final WorkItemApi workItems;
    private final VersionChoice versions;
    private final PreviewRules rules;
    private final Launcher launcher;
    private final SandboxApi sandboxes;
    private final Clock clock;

    public PreviewAdvance(
            PreviewRepository previews,
            WorkItemApi workItems,
            VersionChoice versions,
            PreviewRules rules,
            Launcher launcher,
            SandboxApi sandboxes,
            Clock clock) {
        this.previews = previews;
        this.workItems = workItems;
        this.versions = versions;
        this.rules = rules;
        this.launcher = launcher;
        this.sandboxes = sandboxes;
        this.clock = clock;
    }

    public void advance(UUID id) {
        // At once again if this leaves something to do that need not wait.
        var again = false;
        try {
            look(id);
            remove(id);
            again = launch(id);
            check(id);
        } finally {
            previews.release(id, again ? clock.instant() : clock.instant().plus(INTERVAL));
        }
    }

    private void look(UUID id) {
        var preview = previews.find(id).orElse(null);
        if (preview == null || !preview.state().isLive()) {
            return;
        }
        if (!clock.instant().isBefore(preview.endsAt())) {
            previews.update(id, current -> current.end("Its time is over", null));
            return;
        }
        try {
            var workItem = workItems.find(preview.workItemId()).orElse(null);
            if (workItem == null) {
                previews.update(id, current -> current.end("The work item is gone", null));
                return;
            }
            switch (versions.choose(workItem)) {
                case VersionChoice.Show show -> previews.update(id, current -> current.show(show.version()));
                case VersionChoice.End end -> previews.update(id, current -> current.end(end.reason(), null));
                case VersionChoice.Keep _ -> {}
            }
        } catch (RuntimeException e) {
            // The preview goes on with what it shows, and the next look tries again.
            LOG.log(Level.WARNING, "Could not look for a new version of preview {0}: {1}", id, e.getMessage());
        }
    }

    private void remove(UUID id) {
        var preview = previews.find(id).orElse(null);
        if (preview == null) {
            return;
        }
        for (var generation : preview.toRemove()) {
            var sandbox = Launcher.sandbox(preview, generation.number());
            try {
                previews.recordEgress(id, generation.number(), sandboxes.egress(sandbox));
                sandboxes.destroy(sandbox);
            } catch (SandboxException e) {
                // Tried again later; the sandbox also ends by itself.
                LOG.log(Level.WARNING, "Could not remove a sandbox of preview {0}: {1}", id, e.getMessage());
                continue;
            }
            previews.update(id, current -> current.removed(generation.number()));
        }
    }

    /** Whether another step can follow at once. */
    private boolean launch(UUID id) {
        var preview = previews.find(id).orElse(null);
        var generation = preview == null ? null : preview.starting().orElse(null);
        if (generation == null) {
            return false;
        }
        var number = generation.number();
        try {
            var workItem = workItems.find(preview.workItemId()).orElseThrow();
            var rule = rules.of(preview.repository()).orElse(null);
            if (rule == null) {
                previews.update(id, current -> current.failed(
                        number, "The repository no longer says how its application starts", null));
                return true;
            }
            // The version that is now to be shown must be the one of this generation.
            if (!(versions.choose(workItem) instanceof VersionChoice.Show show)) {
                return false;
            }
            var read = show.change().get();
            if (!read.version().equals(generation.version())) {
                previews.update(id, current -> current.show(read.version()));
                return true;
            }
            var result = launcher.launch(preview, number, rule, read.change());
            previews.update(id, current -> {
                if (result.failure() == null) {
                    current.ready(number);
                } else {
                    current.failed(number, result.failure(), result.output());
                }
            });
            // Ended meanwhile: what was started is removed by the next step.
            return true;
        } catch (SandboxException e) {
            if (e.reason() != SandboxException.Reason.UNAVAILABLE) {
                previews.update(id, current -> current.failed(number, e.getMessage(), null));
                return true;
            }
            LOG.log(Level.WARNING, "No sandbox for preview {0} yet: {1}", id, e.getMessage());
            return false;
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not start preview {0}", id, e);
            return false;
        }
    }

    /** Whether the sandbox that answers is still there, and what left it. */
    private void check(UUID id) {
        var preview = previews.find(id).orElse(null);
        var generation = preview == null ? null : preview.answering().orElse(null);
        var rule = preview == null ? null : rules.of(preview.repository()).orElse(null);
        if (generation == null || rule == null) {
            return;
        }
        var sandbox = Launcher.sandbox(preview, generation.number());
        try {
            previews.recordEgress(id, generation.number(), sandboxes.egress(sandbox));
            // Whatever the application answers, the sandbox is there.
            try (var response =
                    sandboxes.request(sandbox, new ApplicationRequest("GET", rule.ready(), List.of(), null))) {
                LOG.log(Level.DEBUG, "Preview {0} answers {1}", id, response.status());
            } catch (IOException _) {
                // The answer broke off, which says nothing about the sandbox.
            }
        } catch (SandboxException e) {
            if (e.reason() == SandboxException.Reason.LOST) {
                previews.update(id, current -> current.failed(
                        generation.number(), "The sandbox of the preview is gone", null));
            }
        }
    }
}
