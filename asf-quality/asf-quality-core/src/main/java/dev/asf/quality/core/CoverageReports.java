package dev.asf.quality.core;

import dev.asf.quality.core.domain.model.CoverageRule;
import dev.asf.quality.core.domain.model.LineCount;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

/**
 * Reads the line coverage of each source file that a report names. The report was written by the build of the change,
 * so it is untrusted: no DTD or external entity is loaded.
 */
public final class CoverageReports {

    private CoverageReports() {}

    /**
     * The files by the path that the report gives: {@code package/File.java} for JaCoCo, and what {@code SF} says for
     * LCOV.
     *
     * @throws CheckBrokenException if the report cannot be read
     */
    public static Map<String, LineCount> read(CoverageRule.Format format, byte[] report) {
        var files = switch (format) {
            case JACOCO -> jacoco(report);
            case LCOV -> lcov(report);
        };
        if (files.isEmpty()) {
            throw new CheckBrokenException("The check 'coverage' found no source file in the report");
        }
        // Not 100%: a report without its counts would otherwise be a result that no change can raise.
        if (files.values().stream().allMatch(count -> count.total() == 0)) {
            var counted = format == CoverageRule.Format.LCOV ? "LF and LH lines" : "counters of the type LINE";
            throw new CheckBrokenException(
                    "The check 'coverage' found no line to count in the report, which needs " + counted);
        }
        return files;
    }

    private static Map<String, LineCount> jacoco(byte[] report) {
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var files = new LinkedHashMap<String, LineCount>();
        try {
            var xml = factory.createXMLStreamReader(new ByteArrayInputStream(report));
            var pkg = "";
            String file = null;
            while (xml.hasNext()) {
                var event = xml.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    switch (xml.getLocalName()) {
                        case "package" -> pkg = xml.getAttributeValue(null, "name");
                        case "sourcefile" -> file = pkg + "/" + xml.getAttributeValue(null, "name");
                        case "counter" -> {
                            // Only the counters of a source file; classes, methods and totals have their own.
                            if (file != null && "LINE".equals(xml.getAttributeValue(null, "type"))) {
                                var covered = number(xml.getAttributeValue(null, "covered"));
                                var missed = number(xml.getAttributeValue(null, "missed"));
                                files.merge(file, new LineCount(covered, covered + missed), LineCount::plus);
                            }
                        }
                        default -> {}
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("sourcefile")) {
                    file = null;
                }
            }
        } catch (XMLStreamException e) {
            throw new CheckBrokenException("The check 'coverage' cannot read the report");
        }
        return files;
    }

    private static Map<String, LineCount> lcov(byte[] report) {
        var files = new LinkedHashMap<String, LineCount>();
        String file = null;
        long total = 0;
        long hit = 0;
        for (var line : new String(report, StandardCharsets.UTF_8).split("\\R")) {
            if (line.startsWith("SF:")) {
                file = line.substring(3).strip();
                total = 0;
                hit = 0;
            } else if (file != null && line.startsWith("LF:")) {
                total = number(line.substring(3).strip());
            } else if (file != null && line.startsWith("LH:")) {
                hit = number(line.substring(3).strip());
            } else if (file != null && line.equals("end_of_record")) {
                files.merge(file, new LineCount(hit, total), LineCount::plus);
                file = null;
            }
        }
        return files;
    }

    private static long number(String text) {
        try {
            var value = Long.parseLong(text);
            if (value >= 0) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Told below.
        }
        throw new CheckBrokenException("The check 'coverage' found a number that is none in the report");
    }
}
