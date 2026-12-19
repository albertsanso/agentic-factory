package dev.asf.platform.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.text.ParseException;
import java.util.Date;

/**
 * Signs, parses and verifies a throwaway token once, so that the classes of Nimbus are initialized by the thread that
 * wires the process, before it takes requests or starts polling.
 *
 * <p>Otherwise the first calls, which pollers send as soon as a port opens, initialize them together on virtual
 * threads. Waiting for the initialization of a class pins a virtual thread to its carrier; once every carrier waits,
 * the thread that initializes the class cannot get one back when it blocks, and the process freezes.
 */
final class NimbusWarmUp {

    static {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            var pair = generator.generateKeyPair();
            var token = new SignedJWT(
                    new JWSHeader(JWSAlgorithm.ES256),
                    new JWTClaimsSet.Builder()
                            .issuer("warm-up")
                            .audience("warm-up")
                            .issueTime(new Date())
                            .expirationTime(new Date())
                            .build());
            token.sign(new ECDSASigner((ECPrivateKey) pair.getPrivate()));
            var parsed = SignedJWT.parse(token.serialize());
            parsed.getJWTClaimsSet().getAudience();
            if (!parsed.verify(new ECDSAVerifier((ECPublicKey) pair.getPublic()))) {
                throw new IllegalStateException("A token signed here does not verify");
            }
        } catch (GeneralSecurityException | JOSEException | ParseException e) {
            throw new IllegalStateException("Tokens cannot be signed or verified here", e);
        }
    }

    private NimbusWarmUp() {}

    /** Does the warm-up if this process has not done it yet. */
    static void ensure() {
        // The work is in the static initializer, which the JVM runs once.
    }
}
