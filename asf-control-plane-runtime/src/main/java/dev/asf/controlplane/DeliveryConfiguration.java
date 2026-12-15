package dev.asf.controlplane;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.changedelivery.github.GitHubSourceHost;
import dev.asf.changedelivery.github.GitWorkspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;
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
    private static final Pattern BRANCH = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_./-]*");

    @Bean
    DeliveryTargets deliveryTargets(Environment environment) {
        return targets(RepositoryFile.read(environment));
    }

    /** What {@code asf.sandbox.repositories} says about pull requests; a mistake stops the start. */
    static DeliveryTargets targets(Map<String, Map<String, String>> repositories) {
        var targets = new TreeMap<String, DeliveryTarget>();
        repositories.forEach((name, settings) -> {
            var github = settings.get("github");
            if (github == null) {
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
            targets.put(name, new DeliveryTarget(github, base));
        });
        return repository -> Optional.ofNullable(targets.get(repository));
    }

    /** The App is needed only for repositories with {@code github}; then its settings must be there and valid. */
    @Bean
    SourceHost sourceHost(
            Environment environment,
            @Value("${asf.github.app-id:}") String appId,
            @Value("${asf.github.app-key-file:}") String keyFile,
            @Value("${asf.github.api-url}") String apiUrl,
            Clock clock) {
        var withGithub = RepositoryFile.read(environment).entrySet().stream()
                .filter(entry -> entry.getValue().containsKey("github"))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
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
    Workspace workspace(@Value("${asf.github.url}") String url) {
        return new GitWorkspace(url);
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
        public void withdraw(Credential credential, String repository, String branch) {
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
