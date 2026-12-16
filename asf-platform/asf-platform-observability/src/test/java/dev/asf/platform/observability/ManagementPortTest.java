package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.platform.security.InvalidTokenException;
import dev.asf.platform.web.AccessRules;
import dev.asf.platform.web.TokenAuthenticator;
import dev.asf.platform.web.TokenSecurity;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
class ManagementPortTest {

    @SpringBootConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import(TokenSecurity.class)
    static class Application {

        @Bean
        TokenAuthenticator callers() {
            return _ -> {
                throw new InvalidTokenException("no token is good here");
            };
        }

        @Bean
        AccessRules accessRules() {
            return _ -> {};
        }

        @Bean
        Ports ports() {
            return new Ports();
        }
    }

    static class Ports {
        int management;

        @EventListener
        void started(WebServerInitializedEvent event) {
            if ("management".equals(event.getApplicationContext().getServerNamespace())) {
                management = event.getWebServer().getPort();
            }
        }
    }

    @Autowired
    Ports ports;

    @Autowired
    Environment environment;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void theManagementPortAnswersLivenessAndReadinessWithoutATokenAndWithoutDetails() throws Exception {
        for (var probe : new String[] {"liveness", "readiness"}) {
            var response = get(ports.management, "/actuator/health/" + probe);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
        }
    }

    @Test
    void theManagementPortServesNothingElse() throws Exception {
        for (var path : new String[] {"/actuator", "/actuator/health", "/actuator/env", "/actuator/metrics", "/"}) {
            assertThat(get(ports.management, path).statusCode()).as(path).isEqualTo(404);
        }
    }

    @Test
    void theApiPortStillRefusesHealthWithoutAToken() throws Exception {
        var api = environment.getRequiredProperty("local.server.port", Integer.class);
        assertThat(api).isNotEqualTo(ports.management);
        for (var path : new String[] {"/actuator/health", "/actuator/health/readiness"}) {
            assertThat(get(api, path).statusCode()).as(path).isEqualTo(401);
        }
    }

    @Test
    void anotherProcessThatListensAnswersAndOneThatDoesNotIsDown() throws Exception {
        var api = environment.getRequiredProperty("local.server.port", Integer.class);
        assertThat(new Answers(URI.create("http://127.0.0.1:" + api)).health().getStatus().getCode())
                .isEqualTo("UP");
        int free;
        try (var socket = new java.net.ServerSocket(0)) {
            free = socket.getLocalPort();
        }
        assertThat(new Answers(URI.create("http://127.0.0.1:" + free)).health().getStatus().getCode())
                .isEqualTo("DOWN");
    }

    private HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
