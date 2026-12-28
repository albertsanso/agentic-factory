package dev.asf.controlplane;

import dev.asf.execution.api.SandboxApi;
import dev.asf.preview.adapter.web.PreviewFilter;
import dev.asf.preview.adapter.web.PreviewHosts;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.CommandBus;
import org.apache.catalina.connector.Connector;
import org.apache.coyote.AbstractProtocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.Ordered;

/**
 * The second port of the control plane, only for previews, with threads of its own, so that a slow application holds
 * up nothing of the API. Without an address for previews there is none. With the server on a random port, as in
 * tests, this one is random too.
 */
@Configuration
class PreviewConnector {

    private final PreviewAddressSettings addresses;
    private final Connector connector;

    PreviewConnector(
            PreviewAddressSettings addresses,
            @Value("${server.port:8080}") int serverPort,
            @Value("${server.address:127.0.0.1}") String address) {
        this.addresses = addresses;
        if (addresses.pattern().isEmpty()) {
            this.connector = null;
            return;
        }
        connector = new Connector();
        connector.setPort(serverPort == 0 ? 0 : addresses.port());
        connector.setProperty("address", address);
        ((AbstractProtocol<?>) connector.getProtocolHandler())
                .setExecutor(Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("preview-web-", 1).factory()));
    }

    /** The port that previews are served on now, or -1 if none is. */
    int port() {
        return connector == null ? -1 : connector.getLocalPort();
    }

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> previewPort() {
        return factory -> {
            if (connector != null) {
                factory.addAdditionalConnectors(connector);
            }
        };
    }

    @Bean
    FilterRegistrationBean<PreviewFilter> previewPages(@Lazy CommandBus commands, @Lazy SandboxApi sandboxes) {
        var hosts = PreviewHosts.of(addresses.pattern().orElse("http://*.preview.invalid"));
        var registration = new FilterRegistrationBean<>(new PreviewFilter(this::port, hosts, commands, sandboxes));
        // Before anything of the API: its security, and what reads a body.
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
        return registration;
    }
}
