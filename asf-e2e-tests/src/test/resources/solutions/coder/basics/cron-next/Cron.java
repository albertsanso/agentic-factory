import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Reads cron expressions. */
final class Cron {

    private static final List<String> MONTHS = List.of(
            "JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC");
    private static final List<String> DAYS = List.of("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT");

    static Optional<ZonedDateTime> next(String expression, ZonedDateTime after) {
        var fields = expression.strip().split("[ \t]+");
        if (fields.length != 5) {
            throw new IllegalArgumentException(expression);
        }
        var minutes = field(fields[0], 0, 59, List.of(), 0);
        var hours = field(fields[1], 0, 23, List.of(), 0);
        var days = field(fields[2], 1, 31, List.of(), 0);
        var months = field(fields[3], 1, 12, MONTHS, 1);
        var weekdays = field(fields[4], 0, 7, DAYS, 0);
        if (weekdays.get(7)) {
            weekdays.set(0);
        }
        var either = !fields[2].startsWith("*") && !fields[4].startsWith("*");
        var zone = after.getZone();
        // The calendar repeats after 400 years: what has not matched by then never does.
        for (var day = after.toLocalDate(); day.getYear() <= after.getYear() + 401; day = day.plusDays(1)) {
            if (!months.get(day.getMonthValue())) {
                continue;
            }
            var inMonth = days.get(day.getDayOfMonth());
            var inWeek = weekdays.get(day.getDayOfWeek().getValue() % 7);
            if (either ? !(inMonth || inWeek) : !(inMonth && inWeek)) {
                continue;
            }
            for (int hour = hours.nextSetBit(0); hour >= 0; hour = hours.nextSetBit(hour + 1)) {
                for (int minute = minutes.nextSetBit(0); minute >= 0; minute = minutes.nextSetBit(minute + 1)) {
                    var local = LocalDateTime.of(day, java.time.LocalTime.of(hour, minute));
                    if (zone.getRules().getValidOffsets(local).isEmpty()) {
                        continue;
                    }
                    var time = local.atZone(zone).withEarlierOffsetAtOverlap();
                    if (time.toInstant().isAfter(after.toInstant())) {
                        return Optional.of(time);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static BitSet field(String text, int min, int max, List<String> names, int first) {
        var values = new BitSet();
        for (var item : text.split(",", -1)) {
            var parts = item.split("/", -1);
            if (parts.length > 2) {
                throw new IllegalArgumentException(text);
            }
            int step = parts.length == 2 ? number(parts[1]) : 1;
            int from;
            int to;
            if (parts[0].equals("*")) {
                from = min;
                to = max;
            } else {
                var range = parts[0].split("-", -1);
                if (range.length > 2) {
                    throw new IllegalArgumentException(text);
                }
                from = value(range[0], names, first);
                to = range.length == 2 ? value(range[1], names, first) : parts.length == 2 ? max : from;
            }
            if (step < 1 || from < min || to > max || from > to) {
                throw new IllegalArgumentException(text);
            }
            for (int value = from; value <= to; value += step) {
                values.set(value);
            }
        }
        return values;
    }

    private static int value(String text, List<String> names, int first) {
        var index = names.indexOf(text.toUpperCase(Locale.ROOT));
        return index >= 0 ? index + first : number(text);
    }

    private static int number(String text) {
        if (!text.matches("[0-9]{1,4}")) {
            throw new IllegalArgumentException(text);
        }
        return Integer.parseInt(text);
    }
}
