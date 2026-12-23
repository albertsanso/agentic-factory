/** Evaluates integer expressions. */
final class Calc {

    private final String text;
    private int at;

    private Calc(String text) {
        this.text = text;
    }

    static long eval(String expression) {
        new Calc(expression).sum(false);
        var parser = new Calc(expression);
        return parser.sum(true);
    }

    /** With {@code compute} false only the form is checked, so that a wrong form is reported before an overflow. */
    private long sum(boolean compute) {
        var value = product(compute);
        while (true) {
            if (take('+')) {
                var right = product(compute);
                value = compute ? Math.addExact(value, right) : 0;
            } else if (take('-')) {
                var right = product(compute);
                value = compute ? Math.subtractExact(value, right) : 0;
            } else {
                break;
            }
        }
        if (depth == 0 && peek() != 0) {
            throw new IllegalArgumentException(text);
        }
        return value;
    }

    private int depth;

    private long product(boolean compute) {
        var value = unary(compute);
        while (true) {
            char operator = peek();
            if (operator != '*' && operator != '/' && operator != '%') {
                return value;
            }
            at++;
            var right = unary(compute);
            if (compute) {
                value = switch (operator) {
                    case '*' -> Math.multiplyExact(value, right);
                    case '/' -> Math.floorDivExact(value, right);
                    default -> Math.floorMod(value, right);
                };
            }
        }
    }

    private long unary(boolean compute) {
        if (take('-')) {
            skip();
            // The one number that only exists with its sign, unless a power binds it first.
            if (text.startsWith("9223372036854775808", at)) {
                var after = at + 19;
                while (after < text.length() && text.charAt(after) == ' ') {
                    after++;
                }
                if ((after >= text.length() || text.charAt(after) != '^')
                        && (at + 19 >= text.length() || !Character.isDigit(text.charAt(at + 19)))) {
                    at += 19;
                    return Long.MIN_VALUE;
                }
            }
            var value = unary(compute);
            return compute ? Math.negateExact(value) : 0;
        }
        return power(compute);
    }

    private long power(boolean compute) {
        var base = atom(compute);
        if (!take('^')) {
            return base;
        }
        var exponent = unary(compute);
        if (!compute) {
            return 0;
        }
        if (exponent < 0) {
            throw new IllegalArgumentException("negative exponent");
        }
        long result = 1;
        if (base == 0 || base == 1 || base == -1) {
            return exponent == 0 ? 1 : base == -1 && exponent % 2 == 0 ? 1 : base;
        }
        for (long i = 0; i < exponent; i++) {
            result = Math.multiplyExact(result, base);
        }
        return result;
    }

    private long atom(boolean compute) {
        if (take('(')) {
            depth++;
            var value = sum(compute);
            depth--;
            if (!take(')')) {
                throw new IllegalArgumentException(text);
            }
            return value;
        }
        skip();
        int start = at;
        while (at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9') {
            at++;
        }
        return Long.parseLong(text.substring(start, at));
    }

    private void skip() {
        while (at < text.length() && text.charAt(at) == ' ') {
            at++;
        }
    }

    private char peek() {
        skip();
        return at < text.length() ? text.charAt(at) : 0;
    }

    private boolean take(char expected) {
        if (peek() != expected) {
            return false;
        }
        at++;
        return true;
    }
}
