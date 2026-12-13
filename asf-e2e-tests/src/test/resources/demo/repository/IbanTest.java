public class IbanTest {

    public static void main(String[] args) {
        check(true, "DE89370400440532013000");
        check(true, "GB82 WEST 1234 5698 7654 32");
        check(false, "DE89");
        check(false, "89DE370400440532013000");
        check(false, null);
        System.out.println("All tests passed");
    }

    private static void check(boolean expected, String text) {
        if (Iban.isValid(text) != expected) {
            throw new AssertionError("Expected " + expected + " for " + text);
        }
    }
}
