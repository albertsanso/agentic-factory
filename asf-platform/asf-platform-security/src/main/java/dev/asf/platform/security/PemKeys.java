package dev.asf.platform.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECKey;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** P-256 keys in PEM files as OpenSSL writes them: PKCS#8 for private and SPKI for public keys. */
public final class PemKeys {

    private static final String PRIVATE = "PRIVATE KEY";
    private static final String PUBLIC = "PUBLIC KEY";

    private PemKeys() {}

    public static ECPrivateKey privateKey(Path file) {
        var blocks = blocks(file, PRIVATE);
        if (blocks.size() != 1) {
            throw new KeyFileException("%s must hold one private key, not %d".formatted(named(file), blocks.size()));
        }
        try {
            var key = (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(blocks.getFirst()));
            return p256(key, file);
        } catch (GeneralSecurityException e) {
            throw new KeyFileException("%s is not an EC private key".formatted(named(file)), e);
        }
    }

    /** All keys of the file; more than one while a key is being replaced. */
    public static List<ECPublicKey> publicKeys(Path file) {
        var keys = new ArrayList<ECPublicKey>();
        for (var block : blocks(file, PUBLIC)) {
            try {
                var key = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(block));
                keys.add(p256(key, file));
            } catch (GeneralSecurityException e) {
                throw new KeyFileException("%s holds something that is not an EC public key".formatted(named(file)), e);
            }
        }
        if (keys.isEmpty()) {
            throw new KeyFileException("%s holds no public key".formatted(named(file)));
        }
        return List.copyOf(keys);
    }

    /** The keys of these services from {@code <service>.pub} in the directory. Every one of them must be there. */
    public static Map<ServiceName, List<ECPublicKey>> publicKeys(Path directory, Collection<ServiceName> services) {
        var keys = new EnumMap<ServiceName, List<ECPublicKey>>(ServiceName.class);
        for (var service : services) {
            keys.put(service, publicKeys(directory.resolve(service.id() + ".pub")));
        }
        return keys;
    }

    private static <K extends ECKey> K p256(K key, Path file) {
        if (key.getParams().getCurve().getField().getFieldSize() != 256) {
            throw new KeyFileException("%s holds a key of another curve than P-256".formatted(named(file)));
        }
        return key;
    }

    private static List<byte[]> blocks(Path file, String label) {
        String text;
        try {
            text = Files.readString(file);
        } catch (NoSuchFileException e) {
            throw new KeyFileException("The key file %s is missing".formatted(file.toAbsolutePath()), e);
        } catch (IOException e) {
            throw new KeyFileException("%s cannot be read: %s".formatted(named(file), e), e);
        }
        var pattern = Pattern.compile("-----BEGIN " + label + "-----(.*?)-----END " + label + "-----", Pattern.DOTALL);
        try {
            return pattern.matcher(text).results()
                    .map(result -> Base64.getMimeDecoder().decode(result.group(1).strip()))
                    .toList();
        } catch (IllegalArgumentException e) {
            throw new KeyFileException("%s is not a PEM file".formatted(named(file)), e);
        }
    }

    private static String named(Path file) {
        return "The key file " + file.toAbsolutePath();
    }
}
