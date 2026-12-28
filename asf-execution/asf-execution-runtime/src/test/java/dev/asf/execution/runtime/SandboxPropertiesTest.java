package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class SandboxPropertiesTest {

    /** The control plane reads {@code github} and {@code base} of the same file; this process ignores them. */
    @Test
    void ignoresTheKeysOfThePullRequests() {
        var source = new MapConfigurationPropertySource(Map.of(
                "asf.sandbox.container-cli", "podman",
                "asf.sandbox.repositories.api.url", "/home/me/api",
                "asf.sandbox.repositories.api.image", "localhost/api",
                "asf.sandbox.repositories.api.github", "acme/api",
                "asf.sandbox.repositories.api.base", "main"));

        var properties = new Binder(source).bind("asf.sandbox", SandboxProperties.class).get();

        assertThat(properties.repositories())
                .containsExactly(Map.entry("api", new SandboxProperties.RepositoryProperties("/home/me/api", "localhost/api", java.util.List.of())));
    }

    /** Previews and end-to-end tests are the control plane's to read. */
    @Test
    void ignoresHowAnApplicationStarts() {
        var properties = bind(Map.of(
                "asf.sandbox.repositories.api.url", "/home/me/api",
                "asf.sandbox.repositories.api.preview.start[0]", "npm",
                "asf.sandbox.repositories.api.preview.port", "8080",
                "asf.sandbox.repositories.api.end-to-end.command[0]", "npm"));

        assertThat(properties.repositories()).containsOnlyKeys("api");
    }

    @Test
    void isolatesSandboxesUnlessToldOtherwise() {
        var properties = bind(Map.of("asf.sandbox.repositories.api.url", "/home/me/api"));

        assertThat(properties.isolation()).isEqualTo(SandboxProperties.Isolation.OWN_KERNEL);
        assertThat(properties.runtime()).isEqualTo("runsc");
    }

    @Test
    void readsTheIsolationAndTheRuntime() {
        var shared = bind(Map.of("asf.sandbox.isolation", "shared-kernel"));
        var own = bind(Map.of("asf.sandbox.isolation", "own-kernel", "asf.sandbox.runtime", "asf-runsc"));

        assertThat(shared.isolation()).isEqualTo(SandboxProperties.Isolation.SHARED_KERNEL);
        assertThat(own.isolation()).isEqualTo(SandboxProperties.Isolation.OWN_KERNEL);
        assertThat(own.runtime()).isEqualTo("asf-runsc");
    }

    @Test
    void refusesToStartWithAnUnknownIsolation() {
        assertThatThrownBy(() -> bind(Map.of("asf.sandbox.isolation", "none"))).hasStackTraceContaining("isolation");
    }

    private static SandboxProperties bind(Map<String, String> settings) {
        return new Binder(new MapConfigurationPropertySource(settings))
                .bind("asf.sandbox", SandboxProperties.class)
                .get();
    }

    @Test
    void readsTheAllowListOfARepository() {
        var source = new MapConfigurationPropertySource(Map.of(
                "asf.sandbox.egress-proxy-image", "asf/egress-proxy:dev",
                "asf.sandbox.repositories.api.url", "/home/me/api",
                "asf.sandbox.repositories.api.egress[0]", "registry.npmjs.org",
                "asf.sandbox.repositories.api.egress[1]", "pypi.org:443"));

        var properties = new Binder(source).bind("asf.sandbox", SandboxProperties.class).get();

        assertThat(properties.repositories().get("api").egress()).containsExactly("registry.npmjs.org", "pypi.org:443");
        assertThat(properties.egressProxyImage()).isEqualTo("asf/egress-proxy:dev");
    }

    @Test
    void refusesToStartWhenARepositoryHasAnAllowListAndThereIsNoProxyImage() {
        var source = new MapConfigurationPropertySource(Map.of(
                "asf.sandbox.repositories.api.url", "/home/me/api",
                "asf.sandbox.repositories.api.egress[0]", "registry.npmjs.org"));

        assertThatThrownBy(() -> new Binder(source).bind("asf.sandbox", SandboxProperties.class).get())
                .hasStackTraceContaining("egress-proxy-image")
                .hasStackTraceContaining("api");
    }

    @Test
    void needsNoProxyImageWithoutAllowLists() {
        var source = new MapConfigurationPropertySource(Map.of("asf.sandbox.repositories.api.url", "/home/me/api"));

        assertThat(new Binder(source).bind("asf.sandbox", SandboxProperties.class).get().egressProxyImage()).isNull();
    }

    @Test
    void runsSandboxesWithTheContainerToolUnlessTheClusterIsChosen() {
        var properties = bind(Map.of("asf.sandbox.repositories.api.url", "/home/me/api"));

        assertThat(properties.platform()).isEqualTo(SandboxProperties.Platform.CONTAINER_TOOL);
        assertThat(properties.kubernetes().namespace()).isEqualTo("asf-sandboxes");
        assertThat(properties.kubernetes().runtimeClass()).isEqualTo("asf-sandbox");
        assertThat(properties.kubernetes().runtimeClassEgress()).isEqualTo("asf-sandbox-egress");
        assertThat(properties.kubernetes().cpuRequest()).isEqualTo("500m");
        assertThat(properties.kubernetes().startTimeout()).isEqualTo(java.time.Duration.ofMinutes(4));
    }

    @Test
    void refusesToStartOnAClusterWithoutAKubeconfig() {
        assertThatThrownBy(() -> bind(Map.of("asf.sandbox.platform", "kubernetes")))
                .hasStackTraceContaining("kubeconfig");
    }

    @Test
    void refusesToStartOnAClusterWithSandboxesThatShareTheKernel() {
        assertThatThrownBy(() -> bind(Map.of(
                        "asf.sandbox.platform", "kubernetes",
                        "asf.sandbox.kubernetes.kubeconfig", "/secrets/kubeconfig",
                        "asf.sandbox.isolation", "shared-kernel")))
                .hasStackTraceContaining("asf.sandbox.platform")
                .hasStackTraceContaining("asf.sandbox.isolation");
    }

    @Test
    void refusesToStartOnAClusterWithAListOfHostsAndNoProxyImage() {
        assertThatThrownBy(() -> bind(Map.of(
                        "asf.sandbox.platform", "kubernetes",
                        "asf.sandbox.kubernetes.kubeconfig", "/secrets/kubeconfig",
                        "asf.sandbox.repositories.api.url", "/home/me/api",
                        "asf.sandbox.repositories.api.egress[0]", "pypi.org")))
                .hasStackTraceContaining("egress-proxy-image");
    }

    @Test
    void refusesToStartWithAnUnknownPlatform() {
        assertThatThrownBy(() -> bind(Map.of("asf.sandbox.platform", "nomad"))).hasStackTraceContaining("platform");
    }
}
