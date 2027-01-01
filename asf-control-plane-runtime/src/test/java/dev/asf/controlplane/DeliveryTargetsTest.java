package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.github.GitWorkspace;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.boot.env.YamlPropertySourceLoader;

/** What {@code config/repositories.yaml} says about the checks that count, as the control plane reads it. */
class DeliveryTargetsTest {

    @Test
    void onlyARepositoryWithGithubNeedsGit() {
        var withoutGit = new GitWorkspace(
                "/nowhere/git", "https://github.com", "a", "a@example.org", Duration.ofMinutes(1), 1);

        DeliveryConfiguration.requireGit(List.of(), withoutGit);
        assertThatThrownBy(() -> DeliveryConfiguration.requireGit(List.of("api"), withoutGit))
                .hasMessageContaining("Repository 'api' has github")
                .hasMessageContaining("cannot run Git");
    }

    private static DeliveryTarget target(Map<String, Object> properties) {
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test", properties));
        return targets(environment);
    }

    private static DeliveryTarget targets(StandardEnvironment environment) {
        var binder = org.springframework.boot.context.properties.bind.Binder.get(environment);
        return DeliveryConfiguration.targets(
                        DeliveryConfiguration.RepositoryFile.read(environment),
                        name -> binder.bind(
                                        "asf.sandbox.repositories." + name + ".checks",
                                        org.springframework.boot.context.properties.bind.Bindable.listOf(String.class))
                                .orElse(List.of()))
                .find("api")
                .orElseThrow();
    }

    private static DeliveryTarget fromYaml(String yaml) throws Exception {
        var environment = new StandardEnvironment();
        new YamlPropertySourceLoader()
                .load("repositories", new ByteArrayResource(yaml.getBytes()))
                .forEach(environment.getPropertySources()::addFirst);
        return targets(environment);
    }

    @Test
    void withoutChecksAllOfThemCount() {
        assertThat(target(Map.of("asf.sandbox.repositories.api.github", "acme/api")).checks()).isEmpty();
    }

    @Test
    void readsAListOfChecksFromTheFile() throws Exception {
        var target = fromYaml("""
                asf:
                  sandbox:
                    repositories:
                      api:
                        github: acme/api
                        checks: [build, "unit tests"]
                """);

        assertThat(target.checks()).containsExactly("build", "unit tests");
    }

    @Test
    void readsMoreThanTenChecksInTheirOrder() {
        var properties = new LinkedHashMap<String, Object>();
        properties.put("asf.sandbox.repositories.api.github", "acme/api");
        for (var i = 0; i < 12; i++) {
            properties.put("asf.sandbox.repositories.api.checks[" + i + "]", "check-" + i);
        }

        assertThat(target(properties).checks())
                .containsExactly("check-0", "check-1", "check-2", "check-3", "check-4", "check-5", "check-6",
                        "check-7", "check-8", "check-9", "check-10", "check-11");
    }

    @Test
    void readsOneSettingWithNamesSeparatedByCommas() {
        var target = target(Map.of(
                "asf.sandbox.repositories.api.github", "acme/api", "asf.sandbox.repositories.api.checks", "build, test"));

        assertThat(target.checks()).isEqualTo(List.of("build", "test"));
    }

    @Test
    void refusesANameThatIsBlankAndNamesTheSetting() {
        assertThatThrownBy(() -> target(Map.of(
                        "asf.sandbox.repositories.api.github", "acme/api",
                        "asf.sandbox.repositories.api.checks[0]", "build",
                        "asf.sandbox.repositories.api.checks[1]", " ")))
                .hasMessageContaining("Repository 'api'")
                .hasMessageContaining("asf.sandbox.repositories.api.checks must be a list of names of checks");
    }

    @Test
    void buildsAreNeitherWatchedNorRunAgainWithoutTheKey() {
        var target = target(Map.of("asf.sandbox.repositories.api.github", "acme/api"));

        assertThat(target.watchBuilds()).isFalse();
        assertThat(target.rerunBuilds()).isFalse();
    }

    @Test
    void readsWhetherBuildsAreWatchedAndRunAgain() throws Exception {
        var target = fromYaml("""
                asf:
                  sandbox:
                    repositories:
                      api:
                        github: acme/api
                        builds:
                          watch: true
                          rerun: true
                """);

        assertThat(target.watchBuilds()).isTrue();
        assertThat(target.rerunBuilds()).isTrue();
    }

    @Test
    void readsTheTagPrefixAndTheProductionEnvironment() {
        var plain = target(Map.of("asf.sandbox.repositories.api.github", "acme/api"));
        assertThat(plain.tagPrefix()).isEqualTo("v");
        assertThat(plain.production()).isNull();

        var set = target(Map.of(
                "asf.sandbox.repositories.api.github", "acme/api",
                "asf.sandbox.repositories.api.releases.tag-prefix", "api/",
                "asf.sandbox.repositories.api.releases.production", "production"));
        assertThat(set.tagPrefix()).isEqualTo("api/");
        assertThat(set.production()).isEqualTo("production");

        assertThat(target(Map.of(
                                "asf.sandbox.repositories.api.github", "acme/api",
                                "asf.sandbox.repositories.api.releases.tag-prefix", ""))
                        .tagPrefix())
                .isEmpty();
    }

    @Test
    void refusesWhatReleasesDoesNotHaveAndPrefixesThatNoTagCanHave() {
        for (var setting : List.of(
                Map.of("releases.tags", "v"),
                Map.of("releases", "v"),
                Map.of("releases.tag-prefix", "-v"),
                Map.of("releases.tag-prefix", "v.."),
                Map.of("releases.tag-prefix", "my tag"),
                Map.of("releases.production", " "))) {
            var properties = new LinkedHashMap<String, Object>();
            properties.put("asf.sandbox.repositories.api.github", "acme/api");
            setting.forEach((key, value) -> properties.put("asf.sandbox.repositories.api." + key, value));

            assertThatThrownBy(() -> target(properties)).as(setting.toString()).hasMessageContaining("Repository 'api'");
        }
        assertThatThrownBy(() -> target(Map.of("asf.sandbox.repositories.api.releases.tag-prefix", "v")))
                .hasMessageContaining("needs github");
    }

    @Test
    void refusesWhatBuildsDoesNotHaveAndNamesTheRepository() {
        for (var setting : List.of(
                Map.of("builds.retry", "true"), Map.of("builds.rerun", "yes"), Map.of("builds", "true"))) {
            var properties = new LinkedHashMap<String, Object>();
            properties.put("asf.sandbox.repositories.api.github", "acme/api");
            setting.forEach((key, value) -> properties.put("asf.sandbox.repositories.api." + key, value));

            assertThatThrownBy(() -> target(properties)).hasMessageContaining("Repository 'api'");
        }
        assertThatThrownBy(() -> target(Map.of("asf.sandbox.repositories.api.builds.watch", "true")))
                .hasMessageContaining("Repository 'api'")
                .hasMessageContaining("needs github");
    }

    @Test
    void oneBranchIsWatchedForOneRepositoryOnly() {
        assertThatThrownBy(() -> target(Map.of(
                        "asf.sandbox.repositories.api.github", "acme/api",
                        "asf.sandbox.repositories.api.builds.watch", "true",
                        "asf.sandbox.repositories.web.github", "acme/api",
                        "asf.sandbox.repositories.web.builds.watch", "true")))
                .hasMessageContaining("'api'")
                .hasMessageContaining("'web'");
    }

    @Test
    void noUserMayBeNamedAsTheFactoryWhileABranchIsWatched(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory)
            throws Exception {
        var identities = Identities.in(directory);
        identities.addUser("factory", "requester");
        var users = ApiUsers.read(identities.users());
        var environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource(
                "test", Map.of("asf.sandbox.repositories.api.github", "acme/api")));
        var configuration = new DeliveryConfiguration();
        java.util.function.Function<Boolean, org.springframework.beans.factory.SmartInitializingSingleton> start =
                watched -> configuration.factoryIsNoUser(
                        users, environment,
                        _ -> java.util.Optional.of(new DeliveryTarget("acme/api", null, List.of(), watched, false)));

        start.apply(false).afterSingletonsInstantiated();
        assertThatThrownBy(() -> start.apply(true).afterSingletonsInstantiated())
                .hasMessageContaining("user 'factory'");
    }

    @Test
    void readsTheMergeMethodAndRefusesAnUnknownOneWithTheRepository() throws Exception {
        assertThat(target(Map.of("asf.sandbox.repositories.api.github", "acme/api")).mergeMethod()).isEqualTo("merge");
        assertThat(fromYaml("""
                asf:
                  sandbox:
                    repositories:
                      api:
                        github: acme/api
                        github.merge-method: squash
                """).mergeMethod()).isEqualTo("squash");
        assertThatThrownBy(() -> target(Map.of(
                        "asf.sandbox.repositories.api.github", "acme/api",
                        "asf.sandbox.repositories.api.github.merge-method", "fast-forward")))
                .hasMessageContaining("Repository 'api'")
                .hasMessageContaining("merge, squash or rebase");
    }
}
