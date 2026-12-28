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
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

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
        // Only the control plane starts anything but the sandbox of an agent's work: a scan, say. Whatever is not
        // exactly work is taken for something else.
        var put = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.PUT, "/sandboxes/{runId}/{attempt}");
        RequestMatcher otherThanWork = request -> {
            var purposes = request.getParameterValues("purpose");
            return put.matches(request)
                    && purposes != null
                    && !(purposes.length == 1 && purposes[0].equals("WORK"));
        };
        return requests -> requests
                .requestMatchers(otherThanWork)
                .hasAuthority(controlPlane)
                // The control plane also measures coverage in a sandbox of the repository.
                .requestMatchers(HttpMethod.PUT, "/sandboxes/*/*", "/sandboxes/*/*/merge")
                .hasAnyAuthority(toolGateway, controlPlane)
                .requestMatchers(HttpMethod.POST, "/sandboxes/*/*/commands")
                .hasAnyAuthority(toolGateway, controlPlane)
                // The tool gateway removes a sandbox that it created for an attempt that has ended meanwhile.
                .requestMatchers(HttpMethod.DELETE, "/sandboxes/*/*")
                .hasAnyAuthority(controlPlane, toolGateway)
                .requestMatchers(HttpMethod.GET, "/repositories", "/sandboxes/*/*/changes", "/sandboxes/*/*/files",
                        "/sandboxes/*/*/conflicts")
                .hasAuthority(controlPlane)
                // Only the control plane runs applications and asks them.
                .requestMatchers(HttpMethod.POST, "/sandboxes/*/*/application", "/sandboxes/*/*/requests")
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
