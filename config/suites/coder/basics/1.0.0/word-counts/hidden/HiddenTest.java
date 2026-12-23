public class HiddenTest {

    public static void main(String[] args) {
        check(Words.top("b a b c a b", 2).equals(java.util.List.of("b", "a")), "by frequency");
        check(Words.top("pear Apple pear apple fig", 3).equals(java.util.List.of("apple", "pear", "fig")),
                "ties alphabetically, without case");
        check(Words.top("one, two... one! (two) one", 1).equals(java.util.List.of("one")), "punctuation");
        check(Words.top("a b", 5).equals(java.util.List.of("a", "b")), "fewer words than asked");
        check(Words.top("", 3).isEmpty(), "no words");
        check(Words.count("one two") == 2, "count still works");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
