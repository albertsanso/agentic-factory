package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.DeploymentRecordedEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseDeployedEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a fact that a commit of a release reached an environment. It never changes. {@code platformId} is the
 * platform's own ID of it, or null for one that was reported, whose {@code reportedBy} is then the caller.
 */
public class Deployment extends Entity {

    private final UUID id;
    private final String project;
    private final int number;
    private final String repository;
    private final String environment;
    private final Instant at;
    private final String url;
    private final Long platformId;
    private final String reportedBy;

    private Deployment(
            UUID id, String project, int number, String repository, String environment, Instant at, String url,
            Long platformId, String reportedBy) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.number = number;
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.environment = Objects.requireNonNull(environment, "environment must not be null");
        this.at = Objects.requireNonNull(at, "at must not be null");
        this.url = url;
        this.platformId = platformId;
        this.reportedBy = reportedBy;
    }

    public static Deployment of(
            Release release, String repository, String environment, Instant at, String url, Long platformId,
            String reportedBy) {
        var deployment = new Deployment(
                UUID.randomUUID(), release.project(), release.number(), repository, environment, at, url, platformId,
                reportedBy);
        deployment.publishEvent(new DeploymentRecordedEvent(
                deployment, release.version(),
                release.submission().map(ReleaseSubmission::digest).orElse(null)));
        return deployment;
    }

    /** A deployment loaded from storage: no events. */
    public static Deployment createExisting(
            UUID id, String project, int number, String repository, String environment, Instant at, String url,
            Long platformId, String reportedBy) {
        return new Deployment(id, project, number, repository, environment, at, url, platformId, reportedBy);
    }

    /** It is the first that brought the repository into production, with these work items. */
    public void reachedProduction(String version, List<WorkItemId> workItems) {
        publishEvent(new ReleaseDeployedEvent(this, version, workItems));
    }

    public UUID id() {
        return id;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String repository() {
        return repository;
    }

    public String environment() {
        return environment;
    }

    public Instant at() {
        return at;
    }

    public String url() {
        return url;
    }

    public Long platformId() {
        return platformId;
    }

    public String reportedBy() {
        return reportedBy;
    }
}
