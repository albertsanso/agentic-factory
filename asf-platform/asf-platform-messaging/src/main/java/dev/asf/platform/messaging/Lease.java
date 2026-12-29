package dev.asf.platform.messaging;

import java.time.Duration;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Lets one process at a time do a piece of work, by the clock of the database. It only saves work: a process that was
 * paused may still act after its lease went to another one, so what is done under a lease must be safe to do twice.
 */
public class Lease {

    private final JdbcClient jdbc;

    /** Of this process, so that nothing has to be configured per replica. */
    private final UUID holder = UUID.randomUUID();

    public Lease(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Takes the lease if it is free or expired, or renews it if this process holds it. Returns whether this process
     * holds it now, for {@code duration} from now on.
     */
    public boolean hold(String name, Duration duration) {
        if (!duration.isPositive()) {
            throw new IllegalArgumentException("The duration of a lease must be above zero: " + duration);
        }
        return jdbc.sql("""
                        insert into platform.lease as held (name, holder, held_until)
                        values (?, ?, clock_timestamp() + ? * interval '1 millisecond')
                        on conflict (name) do update
                        set holder = excluded.holder, held_until = excluded.held_until
                        where held.holder = excluded.holder or held.held_until <= clock_timestamp()""")
                        .params(name, holder, duration.toMillis())
                        .update()
                == 1;
    }

    /** Gives up what this process holds, so that after an orderly stop nobody waits for it to expire. */
    public void releaseAll() {
        jdbc.sql("delete from platform.lease where holder = ?").param(holder).update();
    }
}
