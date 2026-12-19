package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TokenTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final Keys worker = Keys.generate();
    private final TokenVerifier verifier = verifierAt(NOW);

    private TokenVerifier verifierAt(Instant time) {
        return new TokenVerifier(
                Map.of(ServiceName.AGENT_WORKER, List.of(worker.publicKey())),
                ServiceName.CONTROL_PLANE,
                Clock.fixed(time, ZoneOffset.UTC));
    }

    private String token(ServiceName issuer, Keys keys, ServiceName audience) {
        return new TokenIssuer(issuer, keys.privateKey(), Clock.fixed(NOW, ZoneOffset.UTC))
                .issue(audience)
                .value();
    }

    private String valid() {
        return token(ServiceName.AGENT_WORKER, worker, ServiceName.CONTROL_PLANE);
    }

    private static JWTClaimsSet claims() {
        return new JWTClaimsSet.Builder()
                .issuer("agent-worker")
                .audience("control-plane")
                .issueTime(Date.from(NOW))
                .expirationTime(Date.from(NOW.plusSeconds(300)))
                .build();
    }

    @Test
    void acceptsATokenOfARegisteredKey() {
        assertThat(verifier.verify(valid())).isEqualTo(ServiceName.AGENT_WORKER);
    }

    @Test
    void refusesAnotherKey() {
        var forged = token(ServiceName.AGENT_WORKER, Keys.generate(), ServiceName.CONTROL_PLANE);

        assertRefused(verifier, forged, "matches no key of agent-worker");
    }

    @Test
    void refusesAnotherAudience() {
        assertRefused(verifier, token(ServiceName.AGENT_WORKER, worker, ServiceName.LLM_GATEWAY), "another receiver");
    }

    @Test
    void refusesAnIssuerWithoutAKey() {
        assertRefused(verifier, token(ServiceName.TOOL_GATEWAY, worker, ServiceName.CONTROL_PLANE), "not a known caller");
    }

    @Test
    void refusesAnotherAlgorithm() throws JOSEException {
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims());
        token.sign(new MACSigner(new byte[32]));

        assertRefused(verifier, token.serialize(), "not signed with ES256");
    }

    @Test
    void refusesATokenWithoutASignature() {
        assertRefused(verifier, new PlainJWT(claims()).serialize(), "not a signed token");
        assertRefused(verifier, "nonsense", "not a signed token");
    }

    @Test
    void refusesAnExpiredTokenBeyondTheTolerance() {
        var expiry = NOW.plus(Duration.ofMinutes(5));

        assertThat(verifierAt(expiry.plusSeconds(60)).verify(valid())).isEqualTo(ServiceName.AGENT_WORKER);
        assertRefused(verifierAt(expiry.plusSeconds(61)), valid(), "has expired");
    }

    @Test
    void refusesATokenFromTheFutureBeyondTheTolerance() {
        assertThat(verifierAt(NOW.minusSeconds(60)).verify(valid())).isEqualTo(ServiceName.AGENT_WORKER);
        assertRefused(verifierAt(NOW.minusSeconds(61)), valid(), "not valid yet");
    }

    private static void assertRefused(TokenVerifier verifier, String token, String reason) {
        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining(reason)
                .hasMessageNotContaining(token);
    }
}
