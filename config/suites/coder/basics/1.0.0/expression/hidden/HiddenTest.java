public class HiddenTest {

    public static void main(String[] args) {
        check(Calc.eval("1 + 2 * 3") == 7, "precedence");
        check(Calc.eval("10 - 4 - 3") == 3, "left associative");
        check(Calc.eval("-2^2") == -4, "unary minus is weaker than ^");
        check(Calc.eval("(-2)^2") == 4, "a negative base in parentheses");
        check(Calc.eval("2^3^2") == 512, "right associative");
        check(Calc.eval("2*-3") == -6, "unary after an operator");
        check(Calc.eval("--3") == 3, "two minus signs");
        check(Calc.eval("-7 / 2") == -4, "floored division");
        check(Calc.eval("-7 % 2") == 1, "sign of the divisor");
        check(Calc.eval("7 % -2") == -1, "sign of a negative divisor");
        check(Calc.eval("0^0") == 1, "zero to the zero");
        check(Calc.eval("-9223372036854775808") == Long.MIN_VALUE, "the smallest long");
        check(Calc.eval("-9223372036854775808 + 1") == Long.MIN_VALUE + 1, "the smallest long in a sum");
        check(Calc.eval("(-2)^63") == Long.MIN_VALUE, "a power that is the smallest long");
        check(Calc.eval("1^9223372036854775807") == 1, "a huge exponent of one");
        check(Calc.eval("(-1)^9223372036854775807") == -1, "a huge exponent of minus one");
        throwsArithmetic("9223372036854775807 + 1");
        throwsArithmetic("2^63");
        throwsArithmetic("-(-9223372036854775808)");
        throwsArithmetic("--9223372036854775808");
        throwsArithmetic("-9223372036854775808 / -1");
        throwsArithmetic("1 / 0");
        throwsArithmetic("1 % 0");
        for (var wrong : new String[] {"", " ", "()", "1 +", "1 2", "(1", "1)", "+1", "2^-1", "1.5", "a",
                "9223372036854775808", "-9223372036854775809", "-(9223372036854775808)",
                "2(3)", "* 2"}) {
            try {
                Calc.eval(wrong);
                check(false, "accepted " + wrong);
            } catch (IllegalArgumentException expected) {
                // As asked.
            }
        }
    }

    private static void throwsArithmetic(String expression) {
        try {
            Calc.eval(expression);
            check(false, "no overflow for " + expression);
        } catch (ArithmeticException expected) {
            // As asked.
        }
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
