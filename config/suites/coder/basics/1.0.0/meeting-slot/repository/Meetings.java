import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** Finds a time at which everybody can meet. */
final class Meetings {

    record Busy(Instant from, Instant to) {}

    record Person(ZoneId zone, LocalTime from, LocalTime to, List<Busy> busy) {}

    static Optional<Instant> firstSlot(List<Person> people, Duration length, Instant earliest, Instant latest) {
        throw new UnsupportedOperationException("not written yet");
    }
}
