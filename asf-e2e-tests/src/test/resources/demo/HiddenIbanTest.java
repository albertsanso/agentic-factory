/** Never part of the demo repository, so that no agent can write its code to fit these examples. */
public class HiddenIbanTest {

    public static void main(String[] args) {
        check(true, "DE89370400440532013000");
        check(true, "GB82 WEST 1234 5698 7654 32");
        check(true, "ES9121000418450200051332");
        check(true, "NL91ABNA0417164300");
        check(true, "FR1420041010050500013M02606");
        check(false, "DE88370400440532013000");
        check(false, "DE89370400440532013001");
        check(false, "GB82 WEST 1234 5698 7654 23");
        check(false, "NL91ABNA0417164301");
        check(false, "DE89");
        check(false, "");
        check(false, null);
        System.out.println("Hidden test passed");
    }

    private static void check(boolean expected, String text) {
        if (Iban.isValid(text) != expected) {
            throw new AssertionError("Expected " + expected + " for " + text);
        }
    }
}
