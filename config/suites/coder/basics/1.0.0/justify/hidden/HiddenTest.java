public class HiddenTest {

    public static void main(String[] args) {
        check("", 5);
        check("  \n\n \t ", 5);
        check("one", 5, "one");
        check("aa bb cc dd ee ff gg hh", 9, "aa  bb cc", "dd ee  ff", "gg hh");
        check("a b c d e f g h i j k l m", 8, "a  b c d", "e f g  h", "i  j k l", "m");
        check("aaaa b c dddddd", 6, "aaaa b", "c", "dddddd");
        check("ab cd e f ghij", 7, "ab cd e", "f ghij");
        check("first\n  \n\n\nsecond third", 12, "first", "", "second third");
        check("\n\nx\n\n", 4, "x");
        check("abcdefghij kl", 4, "abc-", "def-", "ghij", "kl");
        check("abcdefgh ij", 5, "abcd-", "efgh", "ij");
        check("abcdef g", 5, "abcd-", "ef g");
        check("xy abcdef", 5, "xy", "abcd-", "ef");
        check("abc", 2, "a-", "bc");
        check("\uD83D\uDE00\uD83D\uDE00 ab cd", 5, "\uD83D\uDE00\uD83D\uDE00 ab", "cd");
        check("\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00", 2, "\uD83D\uDE00-", "\uD83D\uDE00\uD83D\uDE00");
        // Two paragraphs: the sides of the remainder start over in each.
        check("aa bb cc dd ee\n\naa bb cc dd ee", 9, "aa  bb cc", "dd ee", "", "aa  bb cc", "dd ee");
        for (var width : new int[] {1, 0, -3}) {
            try {
                Justify.lines("a", width);
                throw new AssertionError("accepted " + width);
            } catch (IllegalArgumentException expected) {
                // As asked.
            }
        }
    }

    private static void check(String text, int width, String... expected) {
        var lines = Justify.lines(text, width);
        if (!lines.equals(java.util.List.of(expected))) {
            throw new AssertionError(text + " at " + width + " gave " + lines);
        }
    }
}
