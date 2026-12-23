import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Whether a version lies in a range. */
final class Ranges {

    private static final String NUMBER = "(?:0|[1-9][0-9]*)";
    private static final String IDENTIFIER = "(?:0|[1-9][0-9]*|[0-9]*[a-zA-Z-][0-9a-zA-Z-]*)";
    private static final String PRE = "(?:-(" + IDENTIFIER + "(?:\\." + IDENTIFIER + ")*))?";
    private static final String BUILD = "(?:\\+[0-9a-zA-Z-]+(?:\\.[0-9a-zA-Z-]+)*)?";
    private static final Pattern VERSION =
            Pattern.compile("(" + NUMBER + ")\\.(" + NUMBER + ")\\.(" + NUMBER + ")" + PRE + BUILD);
    private static final String PART = "(x|X|\\*|" + NUMBER + ")";
    private static final Pattern PARTIAL =
            Pattern.compile(PART + "(?:\\." + PART + "(?:\\." + PART + PRE + BUILD + ")?)?");

    private record Version(long major, long minor, long patch, String pre) {}

    private record Partial(Long major, Long minor, Long patch, String pre) {
        Version floor() {
            return new Version(value(major), value(minor), value(patch), patch == null ? null : pre);
        }

        private static long value(Long part) {
            return part == null ? 0 : part;
        }
    }

    private record Bound(String operator, Version version) {}

    static boolean matches(String version, String range) {
        var matcher = VERSION.matcher(version);
        if (!matcher.matches()) {
            throw new IllegalArgumentException(version);
        }
        var subject = new Version(Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2)),
                Long.parseLong(matcher.group(3)), matcher.group(4));
        var sets = new ArrayList<List<Bound>>();
        for (var set : range.split("\\|\\|", -1)) {
            sets.add(set(set.strip()));
        }
        return sets.stream().anyMatch(set -> holds(subject, set));
    }

    private static boolean holds(Version subject, List<Bound> set) {
        for (var bound : set) {
            var compared = compare(subject, bound.version());
            var holds = switch (bound.operator()) {
                case "<" -> compared < 0;
                case "<=" -> compared <= 0;
                case ">" -> compared > 0;
                case ">=" -> compared >= 0;
                case "=" -> compared == 0;
                default -> false;
            };
            if (!holds) {
                return false;
            }
        }
        return subject.pre() == null || set.stream().map(Bound::version).anyMatch(v ->
                v.pre() != null && !v.pre().equals("0") && v.major() == subject.major()
                        && v.minor() == subject.minor() && v.patch() == subject.patch());
    }

    private static List<Bound> set(String text) {
        var bounds = new ArrayList<Bound>();
        if (text.isEmpty()) {
            return bounds;
        }
        var tokens = text.split("\\s+");
        if (tokens.length == 3 && tokens[1].equals("-")) {
            var low = partial(tokens[0]);
            var high = partial(tokens[2]);
            if (low.major() != null) {
                bounds.add(new Bound(">=", low.floor()));
            }
            if (high.patch() != null) {
                bounds.add(new Bound("<=", high.floor()));
            } else if (high.major() != null) {
                bounds.add(new Bound("<", above(high)));
            }
            return bounds;
        }
        for (var token : tokens) {
            comparator(token, bounds);
        }
        return bounds;
    }

    private static void comparator(String token, List<Bound> bounds) {
        var operator = token.startsWith(">=") || token.startsWith("<=") ? token.substring(0, 2)
                : !token.isEmpty() && "<>=^~".indexOf(token.charAt(0)) >= 0 ? token.substring(0, 1) : "";
        var partial = partial(token.substring(operator.length()));
        var nothing = new Bound("<", new Version(0, 0, 0, "0"));
        if (partial.major() == null) {
            if (operator.equals(">") || operator.equals("<")) {
                bounds.add(nothing);
            }
            return;
        }
        var exact = partial.patch() != null;
        switch (operator) {
            case "", "=" -> {
                if (exact) {
                    bounds.add(new Bound("=", partial.floor()));
                } else {
                    bounds.add(new Bound(">=", partial.floor()));
                    bounds.add(new Bound("<", above(partial)));
                }
            }
            case ">=" -> bounds.add(new Bound(">=", partial.floor()));
            case "<" -> bounds.add(new Bound("<", partial.floor()));
            case ">" -> bounds.add(exact ? new Bound(">", partial.floor()) : new Bound(">=", above(partial)));
            case "<=" -> bounds.add(exact ? new Bound("<=", partial.floor()) : new Bound("<", above(partial)));
            case "~" -> {
                bounds.add(new Bound(">=", partial.floor()));
                bounds.add(new Bound("<", partial.minor() == null
                        ? new Version(partial.major() + 1, 0, 0, null)
                        : new Version(partial.major(), partial.minor() + 1, 0, null)));
            }
            default -> {
                bounds.add(new Bound(">=", partial.floor()));
                Version upper;
                if (partial.major() > 0 || partial.minor() == null) {
                    upper = new Version(partial.major() + 1, 0, 0, null);
                } else if (partial.minor() > 0 || partial.patch() == null) {
                    upper = new Version(0, partial.minor() + 1, 0, null);
                } else {
                    upper = new Version(0, 0, partial.patch() + 1, null);
                }
                bounds.add(new Bound("<", upper));
            }
        }
    }

    private static Version above(Partial partial) {
        return partial.minor() == null
                ? new Version(partial.major() + 1, 0, 0, null)
                : new Version(partial.major(), partial.minor() + 1, 0, null);
    }

    private static Partial partial(String text) {
        var matcher = PARTIAL.matcher(text);
        if (!matcher.matches()) {
            throw new IllegalArgumentException(text);
        }
        var major = part(matcher.group(1));
        var minor = major == null ? null : part(matcher.group(2));
        var patch = minor == null ? null : part(matcher.group(3));
        return new Partial(major, minor, patch, patch == null ? null : matcher.group(4));
    }

    private static Long part(String text) {
        return text == null || !Character.isDigit(text.charAt(0)) ? null : Long.valueOf(text);
    }

    private static int compare(Version a, Version b) {
        var numbers = a.major() != b.major() ? Long.compare(a.major(), b.major())
                : a.minor() != b.minor() ? Long.compare(a.minor(), b.minor())
                : Long.compare(a.patch(), b.patch());
        if (numbers != 0) {
            return numbers;
        }
        if (a.pre() == null || b.pre() == null) {
            return a.pre() == null ? b.pre() == null ? 0 : 1 : -1;
        }
        var left = a.pre().split("\\.");
        var right = b.pre().split("\\.");
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            var leftNumber = left[i].matches("[0-9]+");
            var rightNumber = right[i].matches("[0-9]+");
            var compared = leftNumber && rightNumber
                    ? new java.math.BigInteger(left[i]).compareTo(new java.math.BigInteger(right[i]))
                    : leftNumber ? -1 : rightNumber ? 1 : left[i].compareTo(right[i]);
            if (compared != 0) {
                return Integer.signum(compared);
            }
        }
        return Integer.compare(left.length, right.length);
    }
}
