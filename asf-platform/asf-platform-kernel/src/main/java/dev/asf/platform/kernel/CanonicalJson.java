package dev.asf.platform.kernel;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Values as JSON with sorted keys and no spaces, so that equal values have equal digests. */
public final class CanonicalJson {

    private CanonicalJson() {}

    public static String write(Object value) {
        var json = new StringBuilder();
        write(value, json);
        return json.toString();
    }

    private static void write(Object value, StringBuilder json) {
        switch (value) {
            case null -> json.append("null");
            case Map<?, ?> map -> {
                var sorted = new TreeMap<String, Object>();
                map.forEach((key, entry) -> sorted.put(String.valueOf(key), entry));
                json.append('{');
                var separator = "";
                for (var entry : sorted.entrySet()) {
                    json.append(separator);
                    string(entry.getKey(), json);
                    json.append(':');
                    write(entry.getValue(), json);
                    separator = ",";
                }
                json.append('}');
            }
            case List<?> list -> {
                json.append('[');
                var separator = "";
                for (var entry : list) {
                    json.append(separator);
                    write(entry, json);
                    separator = ",";
                }
                json.append(']');
            }
            case Number number -> json.append(number);
            case Boolean bool -> json.append(bool);
            default -> string(value.toString(), json);
        }
    }

    private static void string(String value, StringBuilder json) {
        json.append('"');
        for (int i = 0; i < value.length(); i++) {
            var c = value.charAt(i);
            if (c == '"' || c == '\\') {
                json.append('\\').append(c);
            } else if (c < 0x20) {
                json.append("\\u%04x".formatted((int) c));
            } else {
                json.append(c);
            }
        }
        json.append('"');
    }
}
