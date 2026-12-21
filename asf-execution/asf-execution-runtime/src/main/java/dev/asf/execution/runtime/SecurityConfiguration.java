package dev.asf.execution.runtime;

import dev.asf.platform.security.Exposure;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.web.AccessRules;
import dev.asf.platform.web.ServiceCallers;
import dev.asf.platform.web.TokenAuthenticator;
import dev.asf.platform.web.TokenSecurity;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;

/** Who may call the execution process. */
@Configuration(proxyBeanMethods = false)
@Import(TokenSecurity.class)
class SecurityConfiguration {

    @Bean
    TokenAuthenticator callers(@Value("${asf.service-public-keys-dir}") String publicKeys) {
        return ServiceCallers.read(
                Path.of(publicKeys),
                ServiceName.EXECUTION,
                Set.of(ServiceName.CONTROL_PLANE, ServiceName.TOOL_GATEWAY),
                Clock.systemUTC());
    }

    @Bean
    AccessRules accessRules() {
        var controlPlane = ServiceCallers.authority(ServiceName.CONTROL_PLANE);
        var toolGateway = ServiceCallers.authority(ServiceName.TOOL_GATEWAY);
        return requests -> requests
                .requestMatchers(HttpMethod.PUT, "/sandboxes/*/*")
                .hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.POST, "/sandboxes/*/*/commands")
                .hasAuthority(toolGateway)
                // The tool gateway removes a sandbox that it created for an attempt that has ended meanwhile.
                .requestMatchers(HttpMethod.DELETE, "/sandboxes/*/*")
                .hasAnyAuthority(controlPlane, toolGateway)
                .requestMatchers(HttpMethod.GET, "/repositories", "/sandboxes/*/*/changes")
                .hasAuthority(controlPlane)
                // Taking the records of a sandbox is for the control plane, which stores them.
                .requestMatchers(HttpMethod.POST, "/sandboxes/*/*/egress")
                .hasAuthority(controlPlane);
    }

    @Bean
    ApplicationRunner warnIfExposed(ServerProperties server) {
        return _ -> Exposure.check(server.getAddress(), Ssl.isEnabled(server.getSsl()));
    }
}
