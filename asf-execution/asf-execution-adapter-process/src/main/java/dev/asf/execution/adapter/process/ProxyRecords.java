package dev.asf.execution.adapter.process;

import dev.asf.execution.core.domain.model.EgressRecord;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Reads the decisions that the egress proxy of a sandbox writes to its log, one JSON line for each. */
public final class ProxyRecords {

    private static final Pattern RECORD = Pattern.compile(
            "\\{\"sequence\":(\\d+),\"time\":\"([^\"]+)\",\"host\":\"((?:[^\"\\\\]|\\\\.)*)\",\"port\":(\\d+),"
                    + "\"decision\":\"(\\w+)\",\"reason\":\"(\\w+)\"\\}");

    private ProxyRecords() {}

    /** The records among the lines of {@code log}, in the order of their numbers; other lines are ignored. */
    public static List<EgressRecord> parse(String log) {
        var records = new ArrayList<EgressRecord>();
        for (var line : log.split("\n")) {
            var match = RECORD.matcher(line.strip());
            if (match.matches()) {
                records.add(new EgressRecord(
                        Long.parseLong(match.group(1)),
                        Instant.parse(match.group(2)),
                        unescape(match.group(3)),
                        Integer.parseInt(match.group(4)),
                        match.group(5),
                        match.group(6)));
            }
        }
        records.sort(Comparator.comparingLong(EgressRecord::sequence));
        return records;
    }

    private static String unescape(String text) {
        var result = new StringBuilder();
        for (var i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                var next = text.charAt(++i);
                if (next == 'u' && i + 4 < text.length()) {
                    result.append((char) Integer.parseInt(text.substring(i + 1, i + 5), 16));
                    i += 4;
                } else {
                    result.append(next);
                }
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }
}
