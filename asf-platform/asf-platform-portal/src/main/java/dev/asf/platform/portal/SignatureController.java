package dev.asf.platform.portal;

import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where a person who is signed in to the portal confirms with their password that they are about to sign a decision.
 * The password goes to this endpoint alone and is never logged.
 * <p>
 * Nothing here answers 401: the session goes on whatever is wrong with a confirmation.
 */
@RestController
public class SignatureController {

    private static final Logger log = LoggerFactory.getLogger(SignatureController.class);

    private static final int MOST_CHARACTERS = 200;

    private final SignatureStore signatures;
    private final PortalUsers users;
    private final SignInLimit limit;

    SignatureController(SignatureStore signatures, PortalUsers users, SignInLimit limit) {
        this.signatures = signatures;
        this.users = users;
        this.limit = limit;
    }

    @PostMapping("/signatures")
    public ResponseEntity<?> confirm(
            @RequestBody Request body, Principal caller, HttpServletRequest request) {
        // Whoever stole a token of a user must not be able to sign, also with the password.
        if (request.getHeader(HttpHeaders.AUTHORIZATION) != null || SessionCookie.valueOf(request) == null) {
            log.warn("Refused a confirmation of a signature without a session of the portal");
            return refused(HttpStatus.FORBIDDEN, "Sign in to the portal to sign");
        }
        var name = caller.getName();
        if (!users.canSign(name)) {
            return refused(HttpStatus.FORBIDDEN, "You need a password to sign, and you have none");
        }
        if (!usable(body.subject()) || !usable(body.digest())) {
            return refused(HttpStatus.BAD_REQUEST, "'subject' and 'digest' say what is signed");
        }
        var password = body.password() == null ? "" : body.password();
        boolean right;
        try {
            right = password.length() <= MOST_CHARACTERS
                    && limit.check(name, () -> users.signIn(name, password)).isPresent();
        } catch (SignInLimit.TooManyAttemptsException e) {
            log.warn("Refused a confirmation of a signature without checking it: there were too many attempts");
            return refused(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Wait half a minute, and try again");
        }
        if (!right) {
            log.warn("Refused a confirmation of a signature of '{}': the password is wrong", name);
            return refused(HttpStatus.FORBIDDEN, "The password is wrong");
        }
        return ResponseEntity.ok(new Response(signatures.confirm(name, body.subject(), body.digest())));
    }

    private static boolean usable(String text) {
        return text != null && !text.isBlank() && text.length() <= MOST_CHARACTERS;
    }

    private static ResponseEntity<ProblemDetail> refused(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }

    /** {@code subject} names the decision, such as {@code gate:<id>}, and {@code digest} what it is about. */
    public record Request(String password, String subject, String digest) {

        /** Without the password, in case somebody logs it. */
        @Override
        public String toString() {
            return "SignatureRequest[subject=" + subject + "]";
        }
    }

    public record Response(String signature) {

        /** It counts as much as the password until it was used. */
        @Override
        public String toString() {
            return "SignatureResponse";
        }
    }
}
