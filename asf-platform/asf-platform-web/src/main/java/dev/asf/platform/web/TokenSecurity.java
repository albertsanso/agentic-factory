package dev.asf.platform.web;

import dev.asf.platform.security.InvalidTokenException;
import dev.asf.platform.web.CredentialSource.Credential;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AuthenticationFilter;

/**
 * Every request carries a bearer token and is checked against the {@link AccessRules} of the process. There
 * are no sessions, no login page and no CSRF protection: a browser does not send such a header by itself.
 *
 * <p>A process imports this and defines a {@link TokenAuthenticator} and its {@link AccessRules}. One that accepts
 * another credential too defines a {@link CredentialSource}, which must then keep other sites from using it.
 */
@Configuration(proxyBeanMethods = false)
public class TokenSecurity {

    private static final Logger log = LoggerFactory.getLogger(TokenSecurity.class);

    /** As a bean, it also keeps Spring Boot from creating a user with a generated password. */
    @Bean
    AuthenticationManager tokenAuthentication() {
        return request -> {
            try {
                var credential = (Credential) request.getCredentials();
                var caller = credential.authenticator().authenticate(credential.value());
                var authorities =
                        caller.authorities().stream().map(SimpleGrantedAuthority::new).toList();
                return UsernamePasswordAuthenticationToken.authenticated(caller, null, authorities);
            } catch (InvalidTokenException e) {
                throw new BadCredentialsException(e.getMessage());
            }
        };
    }

    @Bean
    SecurityFilterChain tokenFilterChain(
            HttpSecurity http,
            AuthenticationManager tokens,
            TokenAuthenticator authenticator,
            ObjectProvider<CredentialSource> sources,
            AccessRules rules)
            throws Exception {
        var source = sources.getIfAvailable(() -> new BearerToken(authenticator));
        var authentication = new AuthenticationFilter(tokens, request -> credential(source, request));
        // The default redirects; here the request goes on.
        authentication.setSuccessHandler((_, _, _) -> {});
        authentication.setFailureHandler((request, response, failure) -> {
            refuse(request, "an unidentified caller: " + failure.getMessage());
            answer(response, HttpStatus.UNAUTHORIZED);
        });
        return http.csrf(csrf -> csrf.disable())
                .logout(logout -> logout.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(authentication, AuthorizationFilter.class)
                .authorizeHttpRequests(requests -> {
                    // Where a failed request is rendered. Without this, its 400 or 404 would become a 401.
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    rules.apply(requests);
                    requests.anyRequest().denyAll();
                })
                .exceptionHandling(failures -> failures
                        .authenticationEntryPoint((request, response, _) -> {
                            refuse(request, "an unidentified caller: it sends no token");
                            answer(response, HttpStatus.UNAUTHORIZED);
                        })
                        .accessDeniedHandler((request, response, _) -> {
                            var caller = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
                            refuse(request, caller + ": it is not allowed to do this");
                            answer(response, HttpStatus.FORBIDDEN);
                        }))
                .build();
    }

    private static UsernamePasswordAuthenticationToken credential(
            CredentialSource source, HttpServletRequest request) {
        try {
            var credential = source.find(request);
            return credential == null ? null : UsernamePasswordAuthenticationToken.unauthenticated("", credential);
        } catch (InvalidTokenException e) {
            throw new BadCredentialsException(e.getMessage());
        }
    }

    private static void refuse(HttpServletRequest request, String who) {
        log.warn("Refused {} {} of {}", request.getMethod(), request.getRequestURI(), who);
    }

    private static void answer(HttpServletResponse response, HttpStatus status) throws IOException {
        response.setStatus(status.value());
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        var problem = ProblemDetail.forStatusAndDetail(
                status,
                status == HttpStatus.UNAUTHORIZED
                        ? "This needs a valid bearer token"
                        : "The caller is not allowed to do this");
        new JacksonJsonHttpMessageConverter()
                .write(problem, MediaType.APPLICATION_PROBLEM_JSON, new ServletServerHttpResponse(response));
    }
}
