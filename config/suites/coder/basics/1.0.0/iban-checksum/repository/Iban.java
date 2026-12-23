/** Checks International Bank Account Numbers. */
final class Iban {

    static boolean isValid(String text) {
        var compact = text.replace(" ", "");
        return compact.length() >= 15
                && compact.length() <= 34
                && compact.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]+");
    }
}
