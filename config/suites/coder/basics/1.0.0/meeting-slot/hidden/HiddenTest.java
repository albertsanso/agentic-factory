public class HiddenTest {

    public static void main(String[] args) {
        var utc = java.time.ZoneId.of("UTC");
        var berlin = java.time.ZoneId.of("Europe/Berlin");
        var tokyo = java.time.ZoneId.of("Asia/Tokyo");
        var nine = java.time.LocalTime.of(9, 0);
        var five = java.time.LocalTime.of(17, 0);
        var hour = java.time.Duration.ofHours(1);
        var none = java.util.List.<Meetings.Busy>of();
        var plain = new Meetings.Person(utc, nine, five, none);

        check(slot(java.util.List.of(plain), hour, "2027-01-04T00:00:00Z", "2027-01-09T00:00:00Z")
                .equals("2027-01-04T09:00:00Z"), "the start of work");
        check(slot(java.util.List.of(), hour, "2027-01-02T03:00:00Z", "2027-01-02T04:00:00Z")
                .equals("2027-01-02T03:00:00Z"), "nobody");
        check(slot(java.util.List.of(), hour, "2027-01-02T03:00:00Z", "2027-01-02T03:59:00Z").equals("none"), "too short");
        check(slot(java.util.List.of(plain), hour, "2027-01-08T16:30:00Z", "2027-01-12T00:00:00Z")
                .equals("2027-01-11T09:00:00Z"), "over the weekend");
        var busy = new Meetings.Person(utc, nine, five, java.util.List.of(
                busy("2027-01-04T11:00:00Z", "2027-01-04T12:00:00Z"),
                busy("2027-01-04T09:00:00Z", "2027-01-04T10:00:00Z"),
                busy("2027-01-04T09:30:00Z", "2027-01-04T09:45:00Z"),
                busy("2027-01-04T10:30:00Z", "2027-01-04T10:30:00Z")));
        check(slot(java.util.List.of(busy), hour, "2027-01-04T00:00:00Z", "2027-01-09T00:00:00Z")
                .equals("2027-01-04T10:00:00Z"), "between busy intervals, an empty one ignored");
        check(slot(java.util.List.of(new Meetings.Person(tokyo, nine, five, none),
                new Meetings.Person(berlin, java.time.LocalTime.of(8, 0), five, none)), hour,
                "2027-01-04T00:00:00Z", "2027-01-09T00:00:00Z").equals("2027-01-04T07:00:00Z"), "two zones");
        var night = new Meetings.Person(utc, java.time.LocalTime.of(22, 0), java.time.LocalTime.of(6, 0), none);
        check(slot(java.util.List.of(night), hour, "2027-01-09T02:00:00Z", "2027-01-20T00:00:00Z")
                .equals("2027-01-09T02:00:00Z"), "a shift that started on Friday");
        check(slot(java.util.List.of(night), hour, "2027-01-09T05:30:00Z", "2027-01-20T00:00:00Z")
                .equals("2027-01-11T22:00:00Z"), "no shift starts at the weekend");
        var sundayNight = new Meetings.Person(berlin, java.time.LocalTime.of(23, 0), java.time.LocalTime.of(3, 30), none);
        // The clocks in Berlin skip from 02:00 to 03:00 on Sunday 2027-03-28; no shift starts that day.
        check(slot(java.util.List.of(sundayNight), hour, "2027-03-28T00:00:00Z", "2027-04-05T00:00:00Z")
                .equals("2027-03-29T21:00:00Z"), "after the change of the clocks");
        var allDay = new Meetings.Person(utc, java.time.LocalTime.MIDNIGHT, java.time.LocalTime.MIDNIGHT, none);
        check(slot(java.util.List.of(allDay), java.time.Duration.ofHours(30), "2027-01-04T12:00:00Z",
                "2027-01-09T00:00:00Z").equals("2027-01-04T12:00:00Z"), "periods that touch count as one");
        check(slot(java.util.List.of(plain), java.time.Duration.ofHours(9), "2027-01-04T00:00:00Z",
                "2027-01-20T00:00:00Z").equals("none"), "longer than a working period");
        var far = new Meetings.Person(java.time.ZoneId.of("Pacific/Kiritimati"), nine, five, none);
        check(slot(java.util.List.of(far), hour, "2027-01-03T18:00:00Z", "2027-01-06T00:00:00Z")
                .equals("2027-01-03T19:00:00Z"), "a day that is already Monday there");
    }

    private static Meetings.Busy busy(String from, String to) {
        return new Meetings.Busy(java.time.Instant.parse(from), java.time.Instant.parse(to));
    }

    private static String slot(java.util.List<Meetings.Person> people, java.time.Duration length, String from, String to) {
        return Meetings.firstSlot(people, length, java.time.Instant.parse(from), java.time.Instant.parse(to))
                .map(java.time.Instant::toString)
                .orElse("none");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
