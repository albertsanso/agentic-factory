package dev.asf.llmgateway.runtime;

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

/** Who may call the LLM gateway. */
@Configuration(proxyBeanMethods = false)
@Import(TokenSecurity.class)
class SecurityConfiguration {

    @Bean
    TokenAuthenticator callers(@Value("${asf.service-public-keys-dir}") String publicKeys) {
        return ServiceCallers.read(
                Path.of(publicKeys),
                ServiceName.LLM_GATEWAY,
                Set.of(ServiceName.AGENT_WORKER),
                Clock.systemUTC());
    }

    @Bean
    AccessRules accessRules() {
        var agentWorker = ServiceCallers.authority(ServiceName.AGENT_WORKER);
        return requests -> requests.requestMatchers(HttpMethod.POST, "/completions").hasAuthority(agentWorker);
    }

    @Bean
    ApplicationRunner warnIfExposed(ServerProperties server) {
        return _ -> Exposure.check(server.getAddress(), Ssl.isEnabled(server.getSsl()));
    }
}
