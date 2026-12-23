package dev.asf.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/** Reads the token from the header {@code Authorization}, which a browser never sends by itself. */
public final class BearerToken implements CredentialSource {

    private static final String SCHEME = "Bearer ";

    private final TokenAuthenticator tokens;

    public BearerToken(TokenAuthenticator tokens) {
        this.tokens = tokens;
    }

    @Override
    public Credential find(HttpServletRequest request) {
        var header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return null;
        }
        return new Credential(header.substring(SCHEME.length()).strip(), tokens);
    }
}
