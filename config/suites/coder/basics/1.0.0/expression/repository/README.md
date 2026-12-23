# Calc

`Calc.eval` evaluates an expression over 64-bit integers.

- Operands are decimal integers without a sign, parentheses group, and spaces may stand between any two tokens but
  not inside a number.
- Operators, from the weakest to the strongest: binary `+` and `-`; `*`, `/` and `%`; unary `-`; `^`.
  So `-2^2` is `-4` and `(-2)^2` is `4`. `^` is right associative: `2^3^2` is `2^9`. The exponent may itself
  start with unary minus signs. All other binary operators are left associative.
- `/` rounds towards negative infinity, and `a % b` is what remains of that division, so it has the sign of `b`.
- `0^0` is `1`.
- Every value of a `long` can be the result, and every value can be written: `-9223372036854775808` is valid.
  `9223372036854775808` on its own is not.
- A result or an intermediate value that does not fit a `long`, a division or remainder by zero, throws
  `ArithmeticException`. A negative exponent, a number that does not fit (other than as above) and anything that is
  not an expression of this form throw `IllegalArgumentException`.
