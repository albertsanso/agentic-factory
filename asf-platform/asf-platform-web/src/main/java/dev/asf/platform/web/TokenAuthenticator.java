package dev.asf.platform.web;

import dev.asf.platform.security.InvalidTokenException;

/** Tells who holds a bearer token. */
public interface TokenAuthenticator {

    /**
     * The holder of the token.
     *
     * @throws InvalidTokenException if the token is not accepted; its message must not contain the token
     */
    Caller authenticate(String token);
}
