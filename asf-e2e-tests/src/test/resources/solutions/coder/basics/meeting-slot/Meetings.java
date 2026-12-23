import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Finds a time at which everybody can meet. */
final class Meetings {

    record Busy(Instant from, Instant to) {}

    record Person(ZoneId zone, LocalTime from, LocalTime to, List<Busy> busy) {}

    private record Span(Instant from, Instant to) {}

    static Optional<Instant> firstSlot(List<Person> people, Duration length, Instant earliest, Instant latest) {
        var free = new ArrayList<Span>();
        if (earliest.isBefore(latest)) {
            free.add(new Span(earliest, latest));
        }
        for (var person : people) {
            free = intersect(free, free(person, earliest, latest));
        }
        return free.stream()
                .filter(span -> Duration.between(span.from(), span.to()).compareTo(length) >= 0)
                .map(Span::from)
                .findFirst();
    }

    private static List<Span> free(Person person, Instant earliest, Instant latest) {
        var work = new ArrayList<Span>();
        var first = LocalDate.ofInstant(earliest, person.zone()).minusDays(2);
        var last = LocalDate.ofInstant(latest, person.zone()).plusDays(1);
        for (var day = first; !day.isAfter(last); day = day.plusDays(1)) {
            if (day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            var end = person.to().isAfter(person.from()) ? day : day.plusDays(1);
            var from = ZonedDateTime.of(day, person.from(), person.zone()).toInstant();
            var to = ZonedDateTime.of(end, person.to(), person.zone()).toInstant();
            if (from.isBefore(to)) {
                work.add(new Span(from, to));
            }
        }
        work.sort(Comparator.comparing(Span::from));
        var merged = new ArrayList<Span>();
        for (var span : work) {
            if (!merged.isEmpty() && !span.from().isAfter(merged.getLast().to())) {
                var held = merged.removeLast();
                merged.add(new Span(held.from(), held.to().isAfter(span.to()) ? held.to() : span.to()));
            } else {
                merged.add(span);
            }
        }
        List<Span> result = merged;
        for (var busy : person.busy()) {
            if (!busy.from().isBefore(busy.to())) {
                continue;
            }
            var left = new ArrayList<Span>();
            for (var span : result) {
                if (span.from().isBefore(busy.from())) {
                    left.add(new Span(span.from(), min(span.to(), busy.from())));
                }
                if (span.to().isAfter(busy.to())) {
                    left.add(new Span(max(span.from(), busy.to()), span.to()));
                }
            }
            result = left;
        }
        return result;
    }

    private static ArrayList<Span> intersect(List<Span> left, List<Span> right) {
        var both = new ArrayList<Span>();
        for (var a : left) {
            for (var b : right) {
                var from = max(a.from(), b.from());
                var to = min(a.to(), b.to());
                if (from.isBefore(to)) {
                    both.add(new Span(from, to));
                }
            }
        }
        both.sort(Comparator.comparing(Span::from));
        return both;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }
}
