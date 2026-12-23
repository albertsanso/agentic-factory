public class HiddenTest {

    public static void main(String[] args) {
        check(next("* * * * *", "2027-01-04T10:00:30Z").equals("2027-01-04T10:01Z"), "every minute");
        check(next("* * * * *", "2027-01-04T10:00Z").equals("2027-01-04T10:01Z"), "strictly after");
        check(next("*/15 9-17 * * MON-FRI", "2027-01-08T17:45Z").equals("2027-01-11T09:00Z"), "over the weekend");
        check(next("0 0 13 * FRI", "2027-01-01T00:00Z").equals("2027-01-08T00:00Z"), "either day field");
        check(next("0 0 */10 * MON", "2027-01-01T00:00Z").equals("2027-01-11T00:00Z"), "a star makes both needed");
        check(next("0 0 29 FEB *", "2027-01-01T00:00Z").equals("2028-02-29T00:00Z"), "a leap day");
        check(next("0 0 30 2 *", "2027-01-01T00:00Z").equals("none"), "never");
        check(next("0 0 29 2 */7", "2027-01-01T00:00Z").equals("2032-02-29T00:00Z"), "a leap day on a Sunday");
        check(next("5 0 * * 7", "2027-01-04T00:00Z").equals("2027-01-10T00:05Z"), "7 is Sunday");
        check(next("0 12 * * 5-7", "2027-01-09T13:00Z").equals("2027-01-10T12:00Z"), "a range that ends in 7");
        check(next("10/20 * * * *", "2027-01-04T10:31Z").equals("2027-01-04T10:50Z"), "a value with a step");
        check(next("0\t 0  1 jan-mar/2 *", "2027-01-02T00:00Z").equals("2027-03-01T00:00Z"), "names, steps and tabs");
        check(next("30 2 * * *", "2027-03-27T03:00+01:00[Europe/Berlin]")
                .equals("2027-03-29T02:30+02:00[Europe/Berlin]"), "a skipped time does not occur");
        check(next("30 2 * * *", "2027-10-31T02:00+02:00[Europe/Berlin]")
                .equals("2027-10-31T02:30+02:00[Europe/Berlin]"), "the first of two");
        check(next("30 2 * * *", "2027-10-31T02:30+02:00[Europe/Berlin]")
                .equals("2027-11-01T02:30+01:00[Europe/Berlin]"), "not the second of two");
        check(next("30 2 * * *", "2027-10-31T02:10+01:00[Europe/Berlin]")
                .equals("2027-11-01T02:30+01:00[Europe/Berlin]"), "asked during the second hour");
        for (var wrong : new String[] {"", "* * * *", "* * * * * *", "60 * * * *", "* 24 * * *", "* * 0 * *",
                "* * * 13 *", "* * * * 8", "5-1 * * * *", "*/0 * * * *", "1,,2 * * * *", "* * * FOO *", "-1 * * * *",
                "1- * * * *", "* * * * MON-SUN"}) {
            try {
                Cron.next(wrong, java.time.ZonedDateTime.parse("2027-01-01T00:00Z"));
                check(false, "accepted " + wrong);
            } catch (IllegalArgumentException expected) {
                // As asked.
            }
        }
    }

    private static String next(String expression, String after) {
        return Cron.next(expression, java.time.ZonedDateTime.parse(after)).map(Object::toString).orElse("none");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
