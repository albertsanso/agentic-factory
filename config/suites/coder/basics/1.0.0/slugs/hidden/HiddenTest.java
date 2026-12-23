public class HiddenTest {

    public static void main(String[] args) {
        check(Slugs.slug("Hello World").equals("hello-world"), "two words");
        check(Slugs.slug("  Hello,   World!  ").equals("hello-world"), "runs and ends");
        check(Slugs.slug("Java 25: what's new?").equals("java-25-what-s-new"), "punctuation and digits");
        check(Slugs.slug("---").equals(""), "nothing left");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
