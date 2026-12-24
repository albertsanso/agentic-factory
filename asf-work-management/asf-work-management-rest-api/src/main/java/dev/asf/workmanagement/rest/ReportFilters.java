package dev.asf.workmanagement.rest;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** What lists and figures have in common. */
final class ReportFilters {

    private ReportFilters() {}

    /** Without any, every project counts that the caller may see. */
    static Set<String> projects(List<String> names) {
        return names == null
                ? Set.of()
                : names.stream().filter(name -> !name.isBlank()).collect(Collectors.toUnmodifiableSet());
    }
}
