package dev.asf.platform.portal;

import dev.asf.platform.kernel.Signatures;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The confirmations of signatures, in the database, so that every control plane knows them. It holds the SHA-256 of the
 * value and never the value or a password.
 */
class SignatureStore implements Signatures {

    /** How long a confirmation waits for its decision. */
    static final Duration LENGTH = Duration.ofMinutes(2);

    private static final String PREFIX = "asfc_";

    private final JdbcClient jdbc;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    SignatureStore(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** A new confirmation, and forgets those that ended. */
    String confirm(String person, String subject, String digest) {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var value = PREFIX + HexFormat.of().formatHex(bytes);
        var now = clock.instant();
        jdbc.sql("delete from portal.signature_confirmation where ends_at <= ?")
                .param(Timestamp.from(now))
                .update();
        jdbc.sql("""
                        insert into portal.signature_confirmation (value_sha256, user_name, subject, digest, ends_at)
                        values (?, ?, ?, ?, ?)""")
                .params(Sha256.of(value), person, subject, digest, Timestamp.from(now.plus(LENGTH)))
                .update();
        return value;
    }

    /** One statement, so that of two uses at once only one finds it. */
    @Override
    public boolean redeem(String confirmation, String person, String subject, String digest) {
        if (confirmation == null) {
            return false;
        }
        return jdbc.sql("""
                        delete from portal.signature_confirmation
                        where value_sha256 = ? and user_name = ? and subject = ? and digest = ? and ends_at > ?""")
                        .params(Sha256.of(confirmation), person, subject, digest, Timestamp.from(clock.instant()))
                        .update()
                > 0;
    }
}
