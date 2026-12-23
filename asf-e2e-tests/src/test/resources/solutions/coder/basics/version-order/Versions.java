/** Version numbers. */
final class Versions {

    static int compare(String left, String right) {
        var a = left.split("\\.");
        var b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            var compared = Integer.compare(
                    i < a.length ? Integer.parseInt(a[i]) : 0, i < b.length ? Integer.parseInt(b[i]) : 0);
            if (compared != 0) {
                return compared;
            }
        }
        return 0;
    }
}
