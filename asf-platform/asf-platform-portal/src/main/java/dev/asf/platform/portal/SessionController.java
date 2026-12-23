package dev.asf.platform.portal;

import dev.asf.platform.portal.PortalUsers.PortalUser;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Starts, shows and ends the session of a person in the portal. Everybody may call it, so it checks by itself. */
@RestController
public class SessionController {

    private static final Logger log = LoggerFactory.getLogger(SessionController.class);

    private final SessionStore sessions;
    private final SessionCookie cookie;
    private final PortalUsers users;
    private final PortalFiles files;

    SessionController(SessionStore sessions, SessionCookie cookie, PortalUsers users, PortalFiles files) {
        this.sessions = sessions;
        this.cookie = cookie;
        this.users = users;
        this.files = files;
    }

    /** Refuses every token that is not that of a user in the same way, and says no more. */
    @PostMapping("/session")
    public ResponseEntity<?> start(@RequestBody SignIn signIn, HttpServletRequest request) {
        if (!files.served()) {
            log.warn("Refused a sign-in: no portal is served, as ASF_PORTAL_DIR is not set");
            return refused(HttpStatus.NOT_FOUND, "No portal is served here");
        }
        if (!SessionCookie.isFromPortal(request)) {
            log.warn("Refused a sign-in without the header {}", SessionCookie.HEADER);
            return refused(HttpStatus.FORBIDDEN, "Only the portal can start a session");
        }
        var token = signIn.token() == null ? "" : signIn.token().strip();
        var hash = Sha256.of(token);
        var user = users.byTokenHash(hash).orElse(null);
        if (user == null) {
            log.warn("Refused a sign-in: it is not the token of a user");
            return refused(HttpStatus.UNAUTHORIZED, "This token is not valid");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.holding(sessions.start(hash)).toString())
                .body(SessionResponse.of(user));
    }

    @GetMapping("/session")
    public ResponseEntity<SessionResponse> show(Principal caller) {
        return ResponseEntity.of(users.byName(caller.getName()).map(SessionResponse::of));
    }

    /** Also without a session, or with one that has ended: the browser forgets the cookie. */
    @DeleteMapping("/session")
    public ResponseEntity<?> end(HttpServletRequest request) {
        if (!SessionCookie.isFromPortal(request)) {
            return refused(HttpStatus.FORBIDDEN, "Only the portal can end a session");
        }
        var value = SessionCookie.valueOf(request);
        if (value != null) {
            sessions.end(value);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie.removed().toString())
                .build();
    }

    private static ResponseEntity<ProblemDetail> refused(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }

    public record SignIn(String token) {

        /** Without the token, in case somebody logs it. */
        @Override
        public String toString() {
            return "SignIn";
        }
    }

    /** Who is signed in. {@code approves} are the approver roles of the user. */
    public record SessionResponse(String name, String role, List<String> approves) {

        static SessionResponse of(PortalUser user) {
            return new SessionResponse(user.caller().name(), user.role(), user.approverRoles());
        }
    }
}
