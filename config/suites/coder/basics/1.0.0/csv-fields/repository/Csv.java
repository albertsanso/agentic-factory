import java.util.List;

/** Reads lines of comma-separated values. */
final class Csv {

    static List<String> fields(String line) {
        return List.of(line.split(","));
    }
}
