public class HiddenTest {

    public static void main(String[] args) {
        check(Versions.compare("1.10.0", "1.9.0") > 0, "1.10.0 after 1.9.0");
        check(Versions.compare("1.9.0", "1.10.0") < 0, "1.9.0 before 1.10.0");
        check(Versions.compare("2.0.0", "2.0.0") == 0, "equal");
        check(Versions.compare("1.0", "1.0.0") == 0, "a missing part is 0");
        check(Versions.compare("1.0.1", "1.0") > 0, "a further part counts");
        check(Versions.compare("10.0", "9.9.9") > 0, "the first part");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
