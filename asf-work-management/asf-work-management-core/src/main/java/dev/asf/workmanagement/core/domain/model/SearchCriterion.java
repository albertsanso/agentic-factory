package dev.asf.workmanagement.core.domain.model;

import java.util.List;
import java.util.regex.Pattern;

/** What makes a repository affected by a campaign. */
public sealed interface SearchCriterion {

    /** A known vulnerability by its CVE or GHSA ID. */
    record Advisory(String id) implements SearchCriterion {

        private static final Pattern ID = Pattern.compile(
                "CVE-\\d{4}-\\d{4,}|GHSA-[23456789cfghjmpqrvwx]{4}-[23456789cfghjmpqrvwx]{4}-[23456789cfghjmpqrvwx]{4}",
                Pattern.CASE_INSENSITIVE);

        public Advisory {
            if (id == null || !ID.matcher(id).matches()) {
                throw new IllegalArgumentException("Name the advisory by its CVE or GHSA ID");
            }
        }
    }

    /**
     * A dependency by its ecosystem and name.
     *
     * @param version the version that is not affected, or empty
     */
    record Dependency(String ecosystem, String name, String version) implements SearchCriterion {

        public Dependency {
            if (!"Maven".equals(ecosystem) && !"npm".equals(ecosystem)) {
                throw new IllegalArgumentException("The ecosystem of a dependency is Maven or npm");
            }
            if (name == null || name.isBlank() || name.length() > 300) {
                throw new IllegalArgumentException("A dependency has a name of at most 300 characters");
            }
            version = version == null ? "" : version.strip();
            name = name.strip();
        }
    }

    /**
     * A fixed text in the tracked files.
     *
     * @param paths glob patterns of the files, or none for all
     */
    record Text(String text, List<String> paths) implements SearchCriterion {

        public Text {
            if (text == null || text.isBlank() || text.length() > 500 || text.contains("\n") || text.contains("\r")
                    || text.indexOf('\0') >= 0) {
                throw new IllegalArgumentException("A text to search for is one line of at most 500 characters");
            }
            paths = paths == null ? List.of() : List.copyOf(paths);
            if (paths.size() > 20 || paths.stream().anyMatch(p -> p.isBlank() || p.length() > 200
                    || p.indexOf('\0') >= 0)) {
                throw new IllegalArgumentException("At most 20 path patterns of at most 200 characters each");
            }
        }
    }
}
