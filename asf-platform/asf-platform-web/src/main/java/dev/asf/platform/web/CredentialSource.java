package dev.asf.platform.web;

import dev.asf.platform.security.InvalidTokenException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Where a request carries the proof of who sends it. A process that defines none accepts bearer tokens only
 * ({@link BearerToken}).
 */
public interface CredentialSource {

    /**
     * The credential of the request, or null if it has none.
     *
     * @throws InvalidTokenException if it has one that must not be used like this; its message must not contain it
     */
    Credential find(HttpServletRequest request);

    /** {@code authenticator} is the one that knows the holder of {@code value}. */
    record Credential(String value, TokenAuthenticator authenticator) {

        /** Without the value. */
        @Override
        public String toString() {
            return "a credential";
        }
    }
}
