package dev.asf.channels.core.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * What a message says, for any chat system. {@code headline} and {@code facts} are words of the factory, {@code title}
 * is the only text that a person wrote, or null. {@code decide} is null if the message offers no decision.
 */
public record MessageContent(String headline, String title, List<String> facts, List<Link> links, Decide decide) {

    public MessageContent {
        facts = List.copyOf(facts);
        links = List.copyOf(links);
    }

    public record Link(String label, String url) {}

    /**
     * The decision that a message offers: about this gate, and the change with this digest. With
     * {@code needsSignature} the chat offers to request changes only, as people approve in the portal.
     */
    public record Decide(UUID gateId, String digest, boolean needsSignature) {

        public Decide(UUID gateId, String digest) {
            this(gateId, digest, false);
        }

        /**
         * As before there were signatures for a gate without them, so that the fingerprint of a message that was sent
         * before an upgrade stays.
         */
        @Override
        public String toString() {
            return "Decide[gateId=" + gateId + ", digest=" + digest
                    + (needsSignature ? ", needsSignature=true" : "") + "]";
        }
    }

    /** Tells whether a message still says what it should. */
    public String fingerprint() {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
