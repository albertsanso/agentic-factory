package dev.asf.controlplane;

import org.springframework.util.unit.DataSize;
import dev.asf.platform.web.ChangeSizeLimit;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.changedelivery.github.GitHubSourceHost;
import dev.asf.changedelivery.github.GitWorkspace;
import dev.asf.workmanagement.core.application.requestdiagnosis.RequestDiagnosisCommand;
import org.springframework.beans.factory.SmartInitializingSingleton;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.Spans;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.ResolvableType;
import org.springframework.core.env.Environment;

/**
 * Which repositories end with a pull request, and the GitHub App that opens them. Without {@code github} on any
 * repository nothing here needs the App, and the process starts without it.
 */
@Configuration
class DeliveryConfiguration {

    private static final Pattern GITHUB = Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");
    /** Empty, or what a tag name can start with. */
    private static final Pattern TAG_PREFIX = Pattern.compile("([A-Za-z0-9_][A-Za-z0-9_./-]{0,63})?");
    private static final Pattern BRANCH = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_./-]*");

    @Bean
    DeliveryTargets deliveryTargets(Environment environment) {
        var binder = Binder.get(environment);
        return targets(
                RepositoryFile.read(environment),
                name -> binder.bind("asf.sandbox.repositories." + name + ".checks", Bindable.listOf(String.class))
                        .orElse(List.of()));
    }

    /**
     * What {@code asf.sandbox.repositories} says about pull requests; a mistake stops the start. {@code checks} reads
     * the list of checks of a repository, which does not fit in the settings as text.
     */
    static DeliveryTargets targets(
            Map<String, Map<String, String>> repositories, Function<String, List<String>> checks) {
        var targets = new TreeMap<String, DeliveryTarget>();
        var watched = new TreeMap<String, String>();
        repositories.forEach((name, settings) -> {
            var github = settings.get("github");
            var builds = builds(name, settings);
            var releases = releases(name, settings);
            var mergeMethod = mergeMethod(name, settings);
            if (github == null) {
                if (mergeMethod != null) {
                    throw new IllegalStateException("Repository '" + name + "': asf.sandbox.repositories." + name
                            + ".github.merge-method needs github, as only pull requests on GitHub are merged.");
                }
                if (!releases.isEmpty()) {
                    throw new IllegalStateException("Repository '" + name + "': asf.sandbox.repositories." + name
                            + ".releases needs github, as only repositories on GitHub are released.");
                }
                if (!builds.isEmpty()) {
                    throw new IllegalStateException("Repository '" + name + "': asf.sandbox.repositories." + name
                            + ".builds needs github, as only builds of GitHub are read.");
                }
                return;
            }
            var setting = "asf.sandbox.repositories." + name + ".github";
            if (!GITHUB.matcher(github).matches()) {
                throw new IllegalStateException(
                        "Repository '" + name + "': " + setting + " must be owner/name, not '" + github + "'.");
            }
            var base = settings.get("base");
            if (base != null && (!BRANCH.matcher(base).matches() || base.contains("..") || base.endsWith("/"))) {
                throw new IllegalStateException("Repository '" + name + "': asf.sandbox.repositories." + name
                        + ".base is not a branch name: '" + base + "'.");
            }
            var watch = builds.getOrDefault("watch", false);
            if (watch) {
                var other = watched.put(github.toLowerCase(java.util.Locale.ROOT) + "#" + Objects.toString(base, ""), name);
                if (other != null) {
                    throw new IllegalStateException("Repositories '" + other + "' and '" + name
                            + "' both watch the builds of the same branch of " + github
                            + ": set builds.watch for one of them only.");
                }
            }
            targets.put(name, new DeliveryTarget(
                    github, base, checks(name, checks.apply(name)), watch, builds.getOrDefault("rerun", false),
                    releases.getOrDefault("tag-prefix", DeliveryTarget.TAG_PREFIX), releases.get("production"),
                    Objects.toString(mergeMethod, DeliveryTarget.MERGE_METHOD)));
        });
        return repository -> Optional.ofNullable(targets.get(repository));
    }

    /** The setting {@code github.merge-method} of one repository, or null if it is not there. */
    private static String mergeMethod(String repository, Map<String, String> settings) {
        var unknown = settings.keySet().stream()
                .filter(key -> key.startsWith("github.") && !key.equals("github.merge-method"))
                .findFirst();
        if (unknown.isPresent()) {
            throw new IllegalStateException("Repository '" + repository + "': asf.sandbox.repositories." + repository
                    + "." + unknown.get() + " is not known: github has the key merge-method.");
        }
        var method = settings.get("github.merge-method");
        if (method != null && !Set.of("merge", "squash", "rebase").contains(method)) {
            throw new IllegalStateException("Repository '" + repository + "': asf.sandbox.repositories." + repository
                    + ".github.merge-method must be merge, squash or rebase, not '" + method + "'.");
        }
        return method;
    }

    /** The settings {@code builds.watch} and {@code builds.rerun} of one repository, those that are there. */
    private static Map<String, Boolean> builds(String repository, Map<String, String> settings) {
        var builds = new TreeMap<String, Boolean>();
        settings.forEach((key, value) -> {
            if (!key.equals("builds") && !key.startsWith("builds.")) {
                return;
            }
            var setting = "asf.sandbox.repositories." + repository + "." + key;
            var name = key.equals("builds") ? "" : key.substring("builds.".length());
            if (!name.equals("watch") && !name.equals("rerun")) {
                throw new IllegalStateException("Repository '" + repository + "': " + setting
                        + " is not known. builds has watch and rerun.");
            }
            if (!"true".equals(value) && !"false".equals(value)) {
                throw new IllegalStateException(
                        "Repository '" + repository + "': " + setting + " must be true or false, not '" + value + "'.");
            }
            builds.put(name, Boolean.valueOf(value));
        });
        return builds;
    }

    /** The settings {@code releases.tag-prefix} and {@code releases.production}, those that are there. */
    private static Map<String, String> releases(String repository, Map<String, String> settings) {
        var releases = new TreeMap<String, String>();
        settings.forEach((key, value) -> {
            if (!key.equals("releases") && !key.startsWith("releases.")) {
                return;
            }
            var setting = "Repository '" + repository + "': asf.sandbox.repositories." + repository + "." + key;
            var name = key.substring(Math.min(key.length(), "releases.".length()));
            switch (name) {
                case "tag-prefix" -> {
                    if (!TAG_PREFIX.matcher(value).matches() || value.contains("..") || value.contains("//")) {
                        throw new IllegalStateException(setting + " is not the start of a tag name: '" + value + "'.");
                    }
                }
                case "production" -> {
                    if (value.isBlank() || value.length() > 100
                            || value.chars().anyMatch(Character::isISOControl)) {
                        throw new IllegalStateException(setting + " must be the name of an environment.");
                    }
                }
                default -> throw new IllegalStateException(setting
                        + " is not known: releases has the keys tag-prefix and production.");
            }
            releases.put(name, value);
        });
        return releases;
    }

    /**
     * The checks that count when the pull request is followed: {@code checks: [build, test]}, or one setting with
     * the names separated by commas. None means that all count.
     */
    private static List<String> checks(String repository, List<String> names) {
        var cleaned = new ArrayList<String>();
        for (var name : names) {
            var trimmed = name == null ? "" : name.strip();
            if (trimmed.isEmpty() || trimmed.length() > 100 || trimmed.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalStateException("Repository '" + repository + "': asf.sandbox.repositories."
                        + repository + ".checks must be a list of names of checks, such as [build, test].");
            }
            cleaned.add(trimmed);
        }
        return cleaned;
    }

    /** The names of the repositories whose base branch is watched, in order. */
    static List<String> watched(Environment environment, DeliveryTargets targets) {
        return withGithub(environment).stream()
                .filter(name -> targets.find(name).orElseThrow().watchBuilds())
                .toList();
    }

    /** The names of the repositories whose work ends with a pull request. */
    private static List<String> withGithub(Environment environment) {
        return RepositoryFile.read(environment).entrySet().stream()
                .filter(entry -> entry.getValue().containsKey("github"))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    /** The App is needed only for repositories with {@code github}; then its settings must be there and valid. */
    @Bean
    SourceHost sourceHost(
            Environment environment,
            @Value("${asf.github.app-id:}") String appId,
            @Value("${asf.github.app-key-file:}") String keyFile,
            @Value("${asf.github.api-url}") String apiUrl,
            Clock clock) {
        var withGithub = withGithub(environment);
        if (withGithub.isEmpty()) {
            return new NoSourceHost();
        }
        var repository = withGithub.getFirst();
        if (appId.isBlank()) {
            throw new IllegalStateException("Repository '" + repository
                    + "' has github, but the GitHub App is not set: ASF_GITHUB_APP_ID is missing.");
        }
        if (keyFile.isBlank()) {
            throw new IllegalStateException("Repository '" + repository
                    + "' has github, but the key of the GitHub App is not set: ASF_GITHUB_APP_KEY_FILE is missing.");
        }
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        var path = Path.of(keyFile);
        if (!Files.isReadable(path)) {
            throw new IllegalStateException("Repository '" + repository + "' has github, but ASF_GITHUB_APP_KEY_FILE "
                    + "cannot be read: " + keyFile);
        }
        try {
            return GitHubSourceHost.create(apiUrl, appId, path, clock);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Repository '" + repository + "' has github, but ASF_GITHUB_APP_KEY_FILE "
                    + keyFile + " is not a valid RSA private key in PEM form: " + e.getMessage(), e);
        }
    }

    @Bean
    PullRequestPoller pullRequestPoller(
            CommandBus commands, QueryBus queries, @Value("${asf.github.poll-interval}") Duration interval,
            @Value("${asf.github.api-url}") String apiUrl, Spans spans, Lease lease) {
        return new PullRequestPoller(commands, queries, lease, interval, PullRequestPoller.minimum(apiUrl), spans);
    }

    @Bean
    BuildWatchPoller buildWatchPoller(
            CommandBus commands,
            Environment environment,
            DeliveryTargets targets,
            Lease lease,
            @Value("${asf.github.poll-interval}") Duration interval) {
        return new BuildWatchPoller(commands, watched(environment, targets), lease, interval);
    }

    @Bean
    DeploymentPoller deploymentPoller(
            CommandBus commands,
            Environment environment,
            DeliveryTargets targets,
            Lease lease,
            @Value("${asf.github.poll-interval}") Duration interval) {
        var deploying = withGithub(environment).stream()
                .filter(name -> targets.find(name).orElseThrow().production() != null)
                .toList();
        return new DeploymentPoller(commands, deploying, lease, interval);
    }

    /** The factory itself is named as the requester of the diagnoses of watched branches: no user may be. */
    @Bean
    SmartInitializingSingleton factoryIsNoUser(ApiUsers users, Environment environment, DeliveryTargets targets) {
        return () -> {
            if (!watched(environment, targets).isEmpty() && users.find(FACTORY).isPresent()) {
                throw new IllegalStateException("The users file has a user '" + FACTORY + "', which is the name of the "
                        + "factory itself while builds.watch is set for a repository. Rename the user.");
            }
        };
    }

    private static final String FACTORY = RequestDiagnosisCommand.FACTORY;

    @Bean
    Workspace workspace(
            Environment environment,
            @Value("${asf.github.url}") String url,
            @Value("${asf.max-change-size}") DataSize maxChangeSize) {
        var workspace = new GitWorkspace(url, ChangeSizeLimit.bytes(maxChangeSize));
        requireGit(withGithub(environment), workspace);
        return workspace;
    }

    /** Git, too, is needed only for repositories with {@code github}. */
    static void requireGit(List<String> withGithub, GitWorkspace workspace) {
        if (withGithub.isEmpty()) {
            return;
        }
        try {
            workspace.requireGit();
        } catch (IllegalStateException e) {
            throw new IllegalStateException("Repository '" + withGithub.getFirst()
                    + "' has github, but the control plane cannot run Git, which must be installed next to it: "
                    + e.getMessage(), e);
        }
    }

    /** For a process without pull requests: nothing asks for one. */
    private static final class NoSourceHost implements SourceHost {

        private static DeliveryRefused none() {
            return new DeliveryRefused("No repository is configured for pull requests.");
        }

        @Override
        public Credential credential(String repository) {
            throw none();
        }

        @Override
        public String defaultBranch(Credential credential, String repository) {
            throw none();
        }

        @Override
        public PullRequest openPullRequest(
                Credential credential, String repository, String branch, String base, String title, String body) {
            throw none();
        }

        @Override
        public void withdraw(Credential credential, String repository, String branch, boolean deleteBranch) {
            throw none();
        }

        @Override
        public PullRequestState pullRequest(Credential credential, String repository, int number) {
            throw none();
        }

        @Override
        public List<Commit> commits(Credential credential, String repository, int number) {
            throw none();
        }

        @Override
        public List<Review> reviews(Credential credential, String repository, int number) {
            throw none();
        }

        @Override
        public String ownLogin() {
            throw none();
        }

        @Override
        public String postReview(
                Credential credential,
                String repository,
                int number,
                String commit,
                String body,
                List<LineComment> comments) {
            throw none();
        }

        @Override
        public boolean canWrite(Credential credential, String repository, String login) {
            throw none();
        }

        @Override
        public String branchHead(Credential credential, String repository, String branch) {
            throw none();
        }

        @Override
        public String mergeBase(Credential credential, String repository, String base, String head) {
            throw none();
        }

        @Override
        public List<Check> checks(Credential credential, String repository, String commit, LogSize log) {
            throw none();
        }

        @Override
        public List<Build> builds(Credential credential, String repository, String commit) {
            throw none();
        }

        @Override
        public java.util.Optional<Credential> deploymentCredential(String repository) {
            throw none();
        }

        @Override
        public java.util.List<Deployment> deployments(Credential credential, String repository) {
            throw none();
        }

        @Override
        public java.util.List<DeploymentStatus> deploymentStatuses(
                Credential credential, String repository, long deployment) {
            throw none();
        }

        @Override
        public boolean rerun(String repository, long build) {
            throw none();
        }

        @Override
        public List<CommitSummary> commitsSince(
                Credential credential, String repository, String since, String head, int max) {
            throw none();
        }

        @Override
        public String commit(Credential credential, String repository, String ref) {
            throw none();
        }

        @Override
        public Comparison compare(Credential credential, String repository, String base, String head) {
            throw none();
        }

        @Override
        public List<LinkedPullRequest> pullRequestsOf(Credential credential, String repository, String commit) {
            throw none();
        }

        @Override
        public java.util.Optional<String> taggedCommit(Credential credential, String repository, String tag) {
            throw none();
        }

        @Override
        public boolean createTag(
                Credential credential, String repository, String tag, String commit, String message) {
            throw none();
        }

        @Override
        public List<CommitComment> commitComments(Credential credential, String repository, String commit) {
            throw none();
        }

        @Override
        public String commentOnCommit(Credential credential, String repository, String commit, String body) {
            throw none();
        }
    }

    /** The keys of {@code asf.sandbox.repositories} that this process reads: all as text, by repository. */
    static final class RepositoryFile {

        private RepositoryFile() {}

        static Map<String, Map<String, String>> read(Environment environment) {
            var type = ResolvableType.forClassWithGenerics(
                    Map.class,
                    ResolvableType.forClass(String.class),
                    ResolvableType.forClassWithGenerics(Map.class, String.class, String.class));
            Bindable<Map<String, Map<String, String>>> target = Bindable.of(type);
            return Binder.get(environment).bind("asf.sandbox.repositories", target).orElse(Map.of());
        }
    }
}
