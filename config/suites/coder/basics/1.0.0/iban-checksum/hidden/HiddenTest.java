public class HiddenTest {

    public static void main(String[] args) {
        check(Iban.isValid("GB82 WEST 1234 5698 7654 32"), "a valid British IBAN with spaces");
        check(Iban.isValid("DE89370400440532013000"), "a valid German IBAN");
        check(Iban.isValid("NO9386011117947"), "a valid IBAN of the shortest length");
        check(!Iban.isValid("GB82 WEST 1234 5698 7654 33"), "one wrong digit");
        check(!Iban.isValid("GB28 WEST 1234 5698 7654 32"), "swapped check digits");
        check(!Iban.isValid("DE00370400440532013000"), "check digits 00");
        check(!Iban.isValid("GB82"), "too short");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
