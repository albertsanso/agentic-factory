package dev.asf.platform.web;

import dev.asf.platform.security.InvalidTokenException;
import java.security.Principal;
import java.util.List;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** A small controller behind the shared setup. The token "reader" may only read. */
@SpringBootApplication
@Import({TokenSecurity.class, TestApplication.Things.class})
class TestApplication {

    @Bean
    TokenAuthenticator callers() {
        return token -> switch (token) {
            case "reader" -> new Caller("ann", "user ann", List.of("READ"));
            case "writer" -> new Caller("bob", "user bob", List.of("READ", "WRITE"));
            default -> throw new InvalidTokenException("it is unknown");
        };
    }

    @Bean
    AccessRules rules() {
        return requests -> requests
                .requestMatchers(HttpMethod.GET, "/things/*").hasAuthority("READ")
                .requestMatchers(HttpMethod.POST, "/things").hasAuthority("WRITE");
    }

    @RestController
    static class Things {

        @GetMapping("/things/{id}")
        String get(@PathVariable int id, Principal principal) {
            if (id == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            return principal.getName();
        }

        @PostMapping("/things")
        void add(@RequestBody Thing thing) {}

        @GetMapping("/unlisted")
        String unlisted() {
            return "open to nobody";
        }
    }

    record Thing(String name) {}
}
