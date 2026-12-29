package dev.asf.platform.messaging;

import java.sql.SQLException;
import javax.sql.DataSource;

/** Lets replicas that start at the same moment do a part of their start one after the other. */
public class StartLock {

    /** Any number that nothing else in this database locks: "asf" and "start" in ASCII. */
    private static final long KEY = 0x6173667374617274L;

    private final DataSource dataSource;

    public StartLock(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Waits until no other process holds the lock, and runs {@code work}, which uses connections of its own. A lock
     * of the session and not of a transaction, which would be ended for being idle. PostgreSQL releases it if this
     * process dies.
     */
    public void run(Runnable work) {
        try (var connection = dataSource.getConnection()) {
            try (var lock = connection.prepareStatement("select pg_advisory_lock(?)")) {
                lock.setLong(1, KEY);
                lock.execute();
            }
            try {
                work.run();
            } finally {
                // The connection goes back to a pool, which would keep the lock.
                try (var unlock = connection.prepareStatement("select pg_advisory_unlock(?)")) {
                    unlock.setLong(1, KEY);
                    unlock.execute();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The lock for the start of the control plane failed", e);
        }
    }
}
