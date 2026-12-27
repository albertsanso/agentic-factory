package dev.asf.platform.portal;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The sessions, in the database, so that they outlive a restart and every replica knows them. A session points to a
 * user by a key and holds neither a name nor a right: whoever looks it up asks the users of the moment. All times are
 * those of the database.
 */
public class SessionStore {

    /** What the value of a session starts with, which tells it from an API token. */
    static final String PREFIX = "asfs_";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final Duration length;
    private final SecureRandom random = new SecureRandom();

    /** A session lasts for {@code length} from its start and is never extended. */
    public SessionStore(JdbcClient jdbc, TransactionTemplate tx, Duration length) {
        if (length.toSeconds() < 1) {
            throw new IllegalStateException(
                    "ASF_PORTAL_SESSION (asf.portal.session) must be at least one second: " + length);
        }
        this.jdbc = jdbc;
        this.tx = tx;
        this.length = length;
    }

    Duration length() {
        return length;
    }

    /**
     * Starts a session of the user with this key, and forgets those that ended. The key is in the column
     * {@code token_sha256}, whose name is from when it was the hash of the API token.
     */
    String start(byte[] key) {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var value = PREFIX + HexFormat.of().formatHex(bytes);
        tx.executeWithoutResult(_ -> {
            jdbc.sql("delete from portal.session where ends_at <= now()").update();
            jdbc.sql("""
                            insert into portal.session (value_sha256, token_sha256, ends_at)
                            values (?, ?, now() + make_interval(secs => ?))""")
                    .params(Sha256.of(value), key, (double) length.toSeconds())
                    .update();
        });
        return value;
    }

    /** The key of the user of the session, or empty if there is none or it has ended. */
    Optional<byte[]> keyOf(String value) {
        return jdbc.sql("select token_sha256 from portal.session where value_sha256 = ? and ends_at > now()")
                .param(Sha256.of(value))
                .query((row, _) -> row.getBytes(1))
                .optional();
    }

    /** As {@link #keyOf}, of the session whose value has this SHA-256. */
    Optional<byte[]> keyOfHash(byte[] hash) {
        return jdbc.sql("select token_sha256 from portal.session where value_sha256 = ? and ends_at > now()")
                .param(hash)
                .query((row, _) -> row.getBytes(1))
                .optional();
    }

    void end(String value) {
        jdbc.sql("delete from portal.session where value_sha256 = ?")
                .param(Sha256.of(value))
                .update();
    }
}
