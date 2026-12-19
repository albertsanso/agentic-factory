package dev.asf.platform.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

/** Key pairs for tests, and PEM files of them. */
record Keys(ECPrivateKey privateKey, ECPublicKey publicKey) {

    static Keys generate() {
        return generate("secp256r1");
    }

    static Keys generate(String curve) {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(curve));
            KeyPair pair = generator.generateKeyPair();
            return new Keys((ECPrivateKey) pair.getPrivate(), (ECPublicKey) pair.getPublic());
        } catch (GeneralSecurityException e) {
            throw new AssertionError(e);
        }
    }

    String privatePem() {
        return pem("PRIVATE KEY", privateKey.getEncoded());
    }

    String publicPem() {
        return pem("PUBLIC KEY", publicKey.getEncoded());
    }

    static Path write(Path file, String content) throws IOException {
        return Files.writeString(file, content);
    }

    private static String pem(String label, byte[] content) {
        return "-----BEGIN %s-----\n%s\n-----END %s-----\n"
                .formatted(label, Base64.getMimeEncoder().encodeToString(content), label);
    }
}
