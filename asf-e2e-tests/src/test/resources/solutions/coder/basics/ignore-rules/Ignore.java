import java.util.List;
import java.util.regex.Pattern;

/** Which files of a repository are ignored. */
final class Ignore {

    static boolean ignored(List<String> lines, String path) {
        var parts = path.split("/");
        var prefix = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            prefix.append(i == 0 ? "" : "/").append(parts[i]);
            if (decide(lines, prefix.toString(), i < parts.length - 1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean decide(List<String> lines, String path, boolean directory) {
        var ignored = false;
        for (var line : lines) {
            var pattern = line;
            while (pattern.endsWith(" ") && !pattern.endsWith("\\ ")) {
                pattern = pattern.substring(0, pattern.length() - 1);
            }
            if (pattern.isEmpty() || pattern.startsWith("#")) {
                continue;
            }
            var negated = pattern.startsWith("!");
            if (negated) {
                pattern = pattern.substring(1);
            }
            var directoryOnly = pattern.endsWith("/");
            if (directoryOnly) {
                pattern = pattern.substring(0, pattern.length() - 1);
            }
            var anchored = pattern.contains("/");
            if (pattern.startsWith("/")) {
                pattern = pattern.substring(1);
            }
            if (directoryOnly && !directory) {
                continue;
            }
            var subject = anchored ? path : path.substring(path.lastIndexOf('/') + 1);
            if (Pattern.matches(regex(pattern), subject)) {
                ignored = !negated;
            }
        }
        return ignored;
    }

    private static String regex(String glob) {
        var regex = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            var c = glob.charAt(i);
            if (c == '*') {
                var two = i + 1 < glob.length() && glob.charAt(i + 1) == '*';
                var startsPart = i == 0 || glob.charAt(i - 1) == '/';
                if (two && startsPart && i + 2 < glob.length() && glob.charAt(i + 2) == '/') {
                    regex.append("(?:.*/)?");
                    i += 2;
                } else if (two && startsPart && i + 2 == glob.length()) {
                    regex.append(".+");
                    i++;
                } else {
                    regex.append("[^/]*");
                    if (two) {
                        i++;
                    }
                }
            } else if (c == '?') {
                regex.append("[^/]");
            } else if (c == '\\' && i + 1 < glob.length()) {
                regex.append(Pattern.quote(String.valueOf(glob.charAt(++i))));
            } else if (c == '[' && glob.indexOf(']', i + 2) > 0) {
                var end = glob.indexOf(']', i + 2);
                var body = glob.substring(i + 1, end);
                regex.append('[').append(body.startsWith("!") ? "^/" + body.substring(1) : body).append(']');
                i = end;
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return regex.toString();
    }
}
