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
}
