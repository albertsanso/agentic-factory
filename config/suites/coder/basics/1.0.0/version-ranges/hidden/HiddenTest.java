public class HiddenTest {

    public static void main(String[] args) {
        check("1.2.3", "1.2.3", true);
        check("1.2.3+a", "=1.2.3+b", true);
        check("1.2.4", "^1.2.3", true);
        check("2.0.0", "^1.2.3", false);
        check("0.2.9", "^0.2.3", true);
        check("0.3.0", "^0.2.3", false);
        check("0.0.3", "^0.0.3", true);
        check("0.0.4", "^0.0.3", false);
        check("0.0.9", "^0.0", true);
        check("0.9.9", "^0", true);
        check("1.0.0", "^0", false);
        check("1.2.9", "~1.2.3", true);
        check("1.3.0", "~1.2.3", false);
        check("1.9.0", "~1", true);
        check("1.2.9", "1.2", true);
        check("1.3.0", "1.2.x", false);
        check("1.3.0", ">1.2", true);
        check("1.2.9", ">1.2", false);
        check("1.2.9", "<=1.2", true);
        check("1.2.0", "<1.2", false);
        check("2.3.9", "1.2 - 2.3", true);
        check("2.4.0", "1.2 - 2.3", false);
        check("2.3.4", "1.2.3 - 2.3.4", true);
        check("5.0.0", "*", true);
        check("5.0.0", "", true);
        check("1.0.0-a", "*", false);
        check("1.2.4-beta", "^1.2.3", false);
        check("1.2.3-rc.2", "^1.2.3-rc.1", true);
        check("1.2.3-rc.1", "^1.2.3-rc.2", false);
        check("1.2.4-rc.1", "^1.2.3-rc.1", false);
        check("1.3.0", "^1.2.3-rc.1", true);
        check("1.0.0-alpha.10", ">1.0.0-alpha.9", true);
        check("1.0.0-alpha.beta", ">1.0.0-alpha.1", true);
        check("1.0.0-alpha", ">=1.0.0-alpha <1.0.0", true);
        check("1.0.0", ">1.0.0-rc.1", true);
        check("1.0.0-rc.1", "<1.0.0", false);
        check("1.0.0-rc.1", ">=1.0.0-alpha <1.0.0", true);
        check("1.5.0", "<1.0.0 || >=1.4.0 <1.6.0", true);
        check("1.2.0", "<1.0.0 || >=1.4.0", false);
        check("3.0.0", "1.x || 3", true);
        check("1.2.3", ">=1.x", true);
        check("0.9.0", ">=1.x", false);
        check("10.0.0", ">9.0.0", true);
        check("1.2.3", "1.x.9", true);
        for (var wrong : new String[] {"1.2", "01.2.3", "1.2.3-01", "1.2.3-", "a.b.c", ""}) {
            refused(wrong, "*");
        }
        for (var wrong : new String[] {"1.2.3 -", ">= 1.2.3 foo", "^^1.0.0", "1.2.3.4", ">=01.0.0", "- 1.0.0"}) {
            refused("1.0.0", wrong);
        }
    }

    private static void check(String version, String range, boolean expected) {
        if (Ranges.matches(version, range) != expected) {
            throw new AssertionError(version + " in '" + range + "' should be " + expected);
        }
    }

    private static void refused(String version, String range) {
        try {
            Ranges.matches(version, range);
            throw new AssertionError("accepted '" + version + "' in '" + range + "'");
        } catch (IllegalArgumentException expected) {
            // As asked.
        }
    }
}
