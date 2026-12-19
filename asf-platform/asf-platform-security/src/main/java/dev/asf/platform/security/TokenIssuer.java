package dev.asf.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Path;
import java.security.interfaces.ECPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/** Signs the short-lived tokens with which one process identifies itself to another. */
public final class TokenIssuer {

    static final Duration LIFETIME = Duration.ofMinutes(5);

    /** A signed token and the time after which it is no longer accepted. */
    public record Token(String value, Instant expiresAt) {

        @Override
        public String toString() {
            return "Token[expiresAt=" + expiresAt + "]";
        }
    }

    private final ServiceName issuer;
    private final ECPrivateKey key;
    private final Clock clock;

    public TokenIssuer(ServiceName issuer, ECPrivateKey key, Clock clock) {
        this.issuer = issuer;
        this.key = key;
        this.clock = clock;
        NimbusWarmUp.ensure();
    }

    /** With the private key of the file, which must exist. */
    public static TokenIssuer read(ServiceName issuer, Path keyFile, Clock clock) {
        return new TokenIssuer(issuer, PemKeys.privateKey(keyFile), clock);
    }

    public Token issue(ServiceName audience) {
        var now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        var expiresAt = now.plus(LIFETIME);
        var token = new SignedJWT(
                new JWSHeader(JWSAlgorithm.ES256),
                new JWTClaimsSet.Builder()
                        .issuer(issuer.id())
                        .audience(audience.id())
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(expiresAt))
                        .build());
        try {
            token.sign(new ECDSASigner(key));
        } catch (JOSEException e) {
            throw new IllegalStateException("The token of %s cannot be signed".formatted(issuer), e);
        }
        return new Token(token.serialize(), expiresAt);
    }
}
