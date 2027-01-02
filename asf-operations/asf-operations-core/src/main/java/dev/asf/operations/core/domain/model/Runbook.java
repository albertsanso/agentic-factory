package dev.asf.operations.core.domain.model;

import dev.asf.operations.core.domain.event.RunbookApprovedEvent;
import dev.asf.platform.kernel.CanonicalJson;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.albertsanso.commons.model.Entity;

/** One version of a runbook. What a version says never changes; only its approval is added. */
public class Runbook extends Entity {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern VERSION = Pattern.compile("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})");

    private final String name;
    private final String version;
    private final String repository;
    private final List<RunbookAction> actions;
    private Approval approval;

    public record Approval(String by, String reason, Instant at) {}

    private Runbook(String name, String version, String repository, List<RunbookAction> actions, Approval approval) {
        if (name == null || name.length() > 60 || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("the name of a runbook must have a-z, 0-9 and single hyphens");
        }
        if (version == null || !VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("a version is three numbers, such as 1.0.0");
        }
        this.name = name;
        this.version = version;
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.actions = List.copyOf(actions);
        if (this.actions.isEmpty()) {
            throw new IllegalArgumentException("a runbook needs at least one action");
        }
        if (this.actions.stream().map(RunbookAction::id).distinct().count() < this.actions.size()) {
            throw new IllegalArgumentException("two actions have the same id");
        }
        if (this.actions.stream().filter(a -> a.kind() == RunbookAction.Kind.ROLLBACK).count() > 1) {
            throw new IllegalArgumentException("a runbook has at most one rollback");
        }
        this.approval = approval;
    }

    public static Runbook of(String name, String version, String repository, List<RunbookAction> actions) {
        return new Runbook(name, version, repository, actions, null);
    }

    public static Runbook createExisting(
            String name, String version, String repository, List<RunbookAction> actions, Approval approval) {
        return new Runbook(name, version, repository, actions, approval);
    }

    /** What an approval names: everything that the version says. */
    public String digest() {
        var content = new LinkedHashMap<String, Object>();
        content.put("runbook", name);
        content.put("version", version);
        content.put("repository", repository);
        content.put("actions", actions.stream()
                .map(action -> {
                    var one = new LinkedHashMap<String, Object>();
                    one.put("id", action.id());
                    one.put("kind", action.kind().name().toLowerCase(Locale.ROOT));
                    one.put("title", action.title());
                    one.put("workflow", action.workflow());
                    one.put("ref", action.ref());
                    one.put("inputs", action.inputs());
                    return one;
                })
                .toList());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(CanonicalJson.write(content).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    public void approve(String by, String reason, Instant at) {
        if (approval != null) {
            return;
        }
        approval = new Approval(by, reason, at);
        publishEvent(new RunbookApprovedEvent(this));
    }

    /** Orders versions by their numbers. */
    public static int compareVersions(String one, String other) {
        var left = one.split("\\.");
        var right = other.split("\\.");
        for (int i = 0; i < 3; i++) {
            var difference = Long.compare(Long.parseLong(left[i]), Long.parseLong(right[i]));
            if (difference != 0) {
                return (int) Math.signum(difference);
            }
        }
        return 0;
    }

    /** The versions that count: the highest approved one of each name of a repository. */
    public static List<Runbook> counting(Collection<Runbook> all, String repository) {
        var highest = new TreeMap<String, Runbook>();
        all.stream()
                .filter(one -> one.repository.equals(repository) && one.approval != null)
                .forEach(one -> highest.merge(one.name, one,
                        (a, b) -> compareVersions(a.version, b.version) >= 0 ? a : b));
        return List.copyOf(highest.values());
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    public String repository() {
        return repository;
    }

    public List<RunbookAction> actions() {
        return actions;
    }

    /** Null until a person approved it. */
    public Approval approval() {
        return approval;
    }
}
