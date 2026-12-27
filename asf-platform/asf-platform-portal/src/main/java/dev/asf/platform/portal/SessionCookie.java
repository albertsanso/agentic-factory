package dev.asf.platform.portal;

import dev.asf.platform.security.InvalidTokenException;
import dev.asf.platform.web.BearerToken;
import dev.asf.platform.web.CredentialSource;
import dev.asf.platform.web.TokenAuthenticator;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import org.springframework.http.ResponseCookie;

/**
 * Accepts the session of the portal where a request has no bearer token. A browser sends the cookie by itself, also
 * for a page of another site, so a request that may change something also needs the header {@link #HEADER}: a page of
 * another origin cannot send it.
 */
public class SessionCookie implements CredentialSource {

    static final String NAME = "asf_session";
    static final String HEADER = "X-Asf-Portal";

    private static final Set<String> READING = Set.of("GET", "HEAD");

    private final BearerToken bearer;
    private final SessionStore sessions;
    private final PortalUsers users;
    private final boolean enabled;
    private final boolean secure;

    /** Without {@code enabled}, no portal is served and no session is accepted. */
    public SessionCookie(
            TokenAuthenticator tokens, SessionStore sessions, PortalUsers users, boolean enabled, boolean secure) {
        this.bearer = new BearerToken(tokens);
        this.sessions = sessions;
        this.users = users;
        this.enabled = enabled;
        this.secure = secure;
    }

    @Override
    public Credential find(HttpServletRequest request) {
        var token = bearer.find(request);
        if (token != null || !enabled || isOpen(request)) {
            return token;
        }
        if (count(request) > 1) {
            // Somebody else set one of them, such as a page under a domain above this one: neither is used.
            throw new InvalidTokenException("it has two sessions");
        }
        var value = valueOf(request);
        if (value == null) {
            return null;
        }
        if (!READING.contains(request.getMethod()) && !isFromPortal(request)) {
            throw new InvalidTokenException("it uses a session without the header " + HEADER);
        }
        return new Credential(value, this::holder);
    }

    private dev.asf.platform.web.Caller holder(String value) {
        return sessions.keyOf(value)
                .flatMap(users::bySessionKey)
                .map(PortalUsers.PortalUser::caller)
                .orElseThrow(() -> new InvalidTokenException("its session is unknown or has ended"));
    }

    /** What everybody may ask for: a session that has ended must not keep them from the login screen. */
    private static boolean isOpen(HttpServletRequest request) {
        var path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals("/")
                || path.equals("/portal")
                || path.startsWith("/portal/")
                || path.equals("/session") && !READING.contains(request.getMethod());
    }

    static boolean isFromPortal(HttpServletRequest request) {
        return request.getHeader(HEADER) != null;
    }

    private static long count(HttpServletRequest request) {
        return request.getCookies() == null
                ? 0
                : Arrays.stream(request.getCookies())
                        .filter(cookie -> cookie.getName().equals(NAME))
                        .count();
    }

    /** The one session of the request; null without one, or with more than one. */
    static String valueOf(HttpServletRequest request) {
        return request.getCookies() == null || count(request) > 1
                ? null
                : Arrays.stream(request.getCookies())
                        .filter(cookie -> cookie.getName().equals(NAME))
                        .map(jakarta.servlet.http.Cookie::getValue)
                        .findFirst()
                        .orElse(null);
    }

    ResponseCookie holding(String value) {
        return cookie(value, sessions.length());
    }

    /** Makes the browser forget the cookie. */
    ResponseCookie removed() {
        return cookie("", Duration.ZERO);
    }

    private ResponseCookie cookie(String value, Duration age) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/")
                .maxAge(age)
                .build();
    }
}
