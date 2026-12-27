package dev.asf.platform.portal;

import dev.asf.platform.web.Caller;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HexFormat;
import java.util.Optional;

/**
 * What other parts of the process may know of sessions: which one a request uses, and whether it still stands. A
 * reference is the SHA-256 of the value of the session, so it is no credential.
 */
public class PortalSessions {

    private final SessionStore sessions;
    private final PortalUsers users;

    PortalSessions(SessionStore sessions, PortalUsers users) {
        this.sessions = sessions;
        this.users = users;
    }

    /** The session that this request uses; empty if it has a bearer token or none. */
    public Optional<String> reference(HttpServletRequest request) {
        return request.getHeader("Authorization") != null
                ? Optional.empty()
                : Optional.ofNullable(SessionCookie.valueOf(request))
                        .map(value -> HexFormat.of().formatHex(Sha256.of(value)));
    }

    /**
     * The name of the user of the session now; empty once it ended, or the user was removed or has another password or
     * token.
     */
    public Optional<String> userOf(String reference) {
        return sessions.keyOfHash(HexFormat.of().parseHex(reference))
                .flatMap(users::bySessionKey)
                .map(PortalUsers.PortalUser::caller)
                .map(Caller::name);
    }
}
