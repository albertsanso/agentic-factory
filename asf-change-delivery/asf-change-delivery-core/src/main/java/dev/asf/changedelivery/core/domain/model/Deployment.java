package dev.asf.changedelivery.core.domain.model;

import dev.asf.changedelivery.core.domain.event.ChangesDeployedEvent;
import dev.asf.changedelivery.core.domain.event.DeploymentRecordedEvent;
import dev.asf.changedelivery.core.domain.event.ProductionDeployedEvent;
import dev.asf.changedelivery.core.domain.event.ReleaseDeployedEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a fact that a commit of a repository reached an environment. What happened never changes.
 * {@code project} and {@code number} name the release that claims it, and are both null while none does.
 * {@code commit} is null only for one from before it was stored. {@code platformId} is the platform's own ID of it, or
 * null for one that was reported, whose {@code reportedBy} is then the caller.
 */
public class Deployment extends Entity {

    private final UUID id;
    private String project;
    private Integer number;
    private final String repository;
    private final String commit;
    private final String environment;
    private final Instant at;
    private final String url;
    private final Long platformId;
    private final String reportedBy;

    private Deployment(
            UUID id, String project, Integer number, String repository, String commit, String environment,
            Instant at, String url, Long platformId, String reportedBy) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.project = project;
        this.number = number;
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.commit = commit;
        this.environment = Objects.requireNonNull(environment, "environment must not be null");
        this.at = Objects.requireNonNull(at, "at must not be null");
        this.url = url;
        this.platformId = platformId;
        this.reportedBy = reportedBy;
    }

    /** One of the commit that the release holds of the repository. */
    public static Deployment of(
            Release release, String repository, String environment, Instant at, String url, Long platformId,
            String reportedBy) {
        var commit = release.ranges().stream()
                .filter(range -> range.repository().equals(repository))
                .map(ReleaseRange::head)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
        var deployment = new Deployment(
                UUID.randomUUID(), null, null, repository, commit, environment, at, url, platformId, reportedBy);
        deployment.claimedBy(release);
        return deployment;
    }

    /** One that no release claims. */
    public static Deployment unclaimed(
            String repository, String commit, String environment, Instant at, String url, Long platformId,
            String reportedBy) {
        return new Deployment(
                UUID.randomUUID(), null, null, repository, Objects.requireNonNull(commit, "commit must not be null"),
                environment, at, url, platformId, reportedBy);
    }

    /** A deployment loaded from storage: no events. */
    public static Deployment createExisting(
            UUID id, String project, Integer number, String repository, String commit, String environment,
            Instant at, String url, Long platformId, String reportedBy) {
        return new Deployment(
                id, project, number, repository, commit, environment, at, url, platformId, reportedBy);
    }

    public void claimedBy(Release release) {
        if (project != null) {
            throw new IllegalStateException("A release claims this deployment already");
        }
        project = release.project();
        number = release.number();
        publishEvent(new DeploymentRecordedEvent(
                this, release.version(), release.submission().map(ReleaseSubmission::digest).orElse(null)));
    }

    /** It reached the production environment of its repository. */
    public void reachedProduction() {
        publishEvent(new ProductionDeployedEvent(this));
    }

    /** It is the first that brought the repository of its release into production, with these work items. */
    public void reachedProduction(String version, List<WorkItemId> workItems) {
        publishEvent(new ReleaseDeployedEvent(this, version, workItems));
    }

    /** What it brought into production since the deployment before it. */
    public void brought(List<WorkItemId> workItems) {
        publishEvent(new ChangesDeployedEvent(this, workItems));
    }

    public UUID id() {
        return id;
    }

    public String project() {
        return project;
    }

    public Integer number() {
        return number;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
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
