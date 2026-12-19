package dev.asf.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.interfaces.ECPublicKey;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Tells which process signed a token for this one. */
public final class TokenVerifier {

    /** How far the clocks of two machines may differ. */
    static final Duration TOLERANCE = Duration.ofSeconds(60);

    private final Map<ServiceName, List<ECPublicKey>> keys;
    private final ServiceName audience;
    private final Clock clock;

    /** Accepts tokens for {@code audience} from the services that have keys here. */
    public TokenVerifier(Map<ServiceName, List<ECPublicKey>> keys, ServiceName audience, Clock clock) {
        this.keys = Map.copyOf(keys);
        this.audience = audience;
        this.clock = clock;
        NimbusWarmUp.ensure();
    }

    /**
     * The caller that signed the token.
     *
     * @throws InvalidTokenException if the token is not accepted
     */
    public ServiceName verify(String token) {
        SignedJWT signed;
        JWTClaimsSet claims;
        try {
            signed = SignedJWT.parse(token);
            claims = signed.getJWTClaimsSet();
        } catch (ParseException _) {
            // The message of the parser can contain the token.
            throw new InvalidTokenException("it is not a signed token");
        }
        if (!JWSAlgorithm.ES256.equals(signed.getHeader().getAlgorithm())) {
            throw new InvalidTokenException("it is not signed with ES256");
        }
        var caller = ServiceName.of(claims.getIssuer())
                .filter(keys::containsKey)
                .orElseThrow(() -> new InvalidTokenException("its issuer is not a known caller"));
        if (keys.get(caller).stream().noneMatch(key -> signedWith(signed, key))) {
            throw new InvalidTokenException("its signature matches no key of " + caller);
        }
        if (!claims.getAudience().equals(List.of(audience.id()))) {
            throw new InvalidTokenException("the token of %s is meant for another receiver".formatted(caller));
        }
        var now = clock.instant();
        if (claims.getIssueTime() == null || claims.getExpirationTime() == null) {
            throw new InvalidTokenException("the token of %s does not say how long it is valid".formatted(caller));
        }
        if (now.isAfter(claims.getExpirationTime().toInstant().plus(TOLERANCE))) {
            throw new InvalidTokenException("the token of %s has expired".formatted(caller));
        }
        if (now.isBefore(claims.getIssueTime().toInstant().minus(TOLERANCE))) {
            throw new InvalidTokenException("the token of %s is not valid yet".formatted(caller));
        }
        return caller;
    }

    private static boolean signedWith(SignedJWT token, ECPublicKey key) {
        try {
            return token.verify(new ECDSAVerifier(key));
        } catch (JOSEException _) {
            return false;
        }
    }
}
