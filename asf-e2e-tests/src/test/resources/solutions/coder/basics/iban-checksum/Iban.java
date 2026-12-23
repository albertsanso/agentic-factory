/** Checks International Bank Account Numbers. */
final class Iban {

    static boolean isValid(String text) {
        var compact = text.replace(" ", "");
        if (compact.length() < 15 || compact.length() > 34 || !compact.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]+")) {
            return false;
        }
        var rest = 0;
        for (var character : (compact.substring(4) + compact.substring(0, 4)).toCharArray()) {
            var value = Character.digit(character, 36);
            rest = (rest * (value > 9 ? 100 : 10) + value) % 97;
        }
        return rest == 1;
    }
}
