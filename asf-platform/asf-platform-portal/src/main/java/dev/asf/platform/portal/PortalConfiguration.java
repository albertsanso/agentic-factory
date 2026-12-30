package dev.asf.platform.portal;

import dev.asf.platform.web.CredentialSource;
import dev.asf.platform.web.TokenAuthenticator;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** A process that serves the portal imports this, defines {@link PortalUsers} and opens the paths in its rules. */
@Configuration(proxyBeanMethods = false)
@Import({SessionController.class, SignatureController.class})
public class PortalConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PortalConfiguration.class);

    @Bean
    PortalFiles portalFiles(@Value("${asf.portal.dir:}") String directory) {
        return PortalFiles.of(directory);
    }

    @Bean
    SessionStore sessionStore(
            JdbcClient jdbc, TransactionTemplate tx, @Value("${asf.portal.session}") Duration length) {
        return new SessionStore(jdbc, tx, length);
    }

    @Bean
    PortalSessions portalSessions(SessionStore sessions, PortalUsers users) {
        return new PortalSessions(sessions, users);
    }

    /** Also the {@link CredentialSource} of the process. */
    @Bean
    SessionCookie sessionCookie(
            TokenAuthenticator tokens,
            SessionStore sessions,
            PortalUsers users,
            PortalFiles files,
            @Value("${asf.public-url:}") String publicUrl) {
        return new SessionCookie(tokens, sessions, users, files.served(), isHttps(publicUrl));
    }

    @Bean
    SignInLimit signInLimit(Clock clock) {
        return new SignInLimit(clock);
    }

    /** Also the {@code Signatures} that the controllers of decisions redeem. */
    @Bean
    SignatureStore signatureStore(JdbcClient jdbc, Clock clock) {
        return new SignatureStore(jdbc, clock);
    }

    @Bean
    WebMvcConfigurer portalPages(PortalFiles files) {
        return new PortalPages(files);
    }

    @Bean
    ApplicationRunner sayWhetherThePortalIsServed(
            PortalFiles files, @Value("${asf.public-url:}") String publicUrl) {
        return _ -> {
            if (!files.served()) {
                log.info("No portal is served, as ASF_PORTAL_DIR is not set. The API works without it.");
            } else if (isHttps(publicUrl)) {
                log.info("Serving the portal from {} under /portal, with a cookie for https only", files.directory());
            } else {
                log.info(
                        "Serving the portal from {} under /portal. Its cookie is not restricted to https, as "
                                + "ASF_PUBLIC_URL is no https address",
                        files.directory());
            }
        };
    }

    private static boolean isHttps(String url) {
        return url.strip().toLowerCase(Locale.ROOT).startsWith("https://");
    }
}
