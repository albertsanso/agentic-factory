package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.ContextPackReport.Inclusion;
import dev.asf.agentexecution.api.ContextPackReport.Part;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Writes the ranked material into a pack that stays within its limit and is marked as content of the repository.
 * A token is counted as three bytes of UTF-8, which overestimates the usual text and code.
 */
public final class ContextPacker {

    public static final int BYTES_PER_TOKEN = 3;

    /** The path under which the map is recorded. */
    public static final String MAP_PATH = "(map)";

    /** Kept free for the list of files left out, when there are any. */
    private static final int LIST_BYTES = 500 * BYTES_PER_TOKEN;

    private static final int MAX_LISTED = 50;

    private static final String ALTERED = "(The change under work alters this file. This is the file from before it.)\n";
    private static final String CUT = "(Cut here: the file is longer. Read the rest with read_file.)\n";
    private static final String RECORDS = "## Decision records\n";
    private static final String LEFT_OUT = "## Left out\nRelevant, but too large for this pack:\n";
    /** Room for "and N more". */
    private static final int MORE_BYTES = 30;

    private final SecureRandom random = new SecureRandom();

    /**
     * One relevant file, or the map. {@code text} is the content of a standards file or of the map, and the title
     * of a decision record, which may be empty. {@code altered} says that the change under work alters the file.
     */
    public record Material(String path, int rank, long size, String sha256, String text, boolean altered) {}

    /** The pack as it is sent, with its estimated size and what became of each part. */
    public record Pack(String text, int tokens, List<Part> parts) {}

    /** {@code material} is in the order of its rank. */
    public Pack pack(String commit, int limitTokens, List<Material> material) {
        var nonce = new byte[16];
        random.nextBytes(nonce);
        var tag = "repository-context-" + HexFormat.of().formatHex(nonce);
        var head = "<%s>\nCommit %s\n".formatted(tag, commit);
        var foot = "</%s>".formatted(tag);
        var budget = limitTokens * BYTES_PER_TOKEN - bytes(head) - bytes(foot);
        var all = fill(material, budget);
        var filled = all.complete() ? all : fill(material, budget - LIST_BYTES);
        var text = head + filled.body() + leftOut(filled.parts()) + foot;
        return new Pack(text, (bytes(text) + BYTES_PER_TOKEN - 1) / BYTES_PER_TOKEN, filled.parts());
    }

    private record Filled(String body, List<Part> parts, boolean complete) {}

    private static Filled fill(List<Material> material, int budget) {
        var body = new StringBuilder();
        var parts = new ArrayList<Part>();
        var left = budget;
        var complete = true;
        var records = false;
        for (var item : material) {
            var block = block(item);
            if (item.rank() == ContextSelection.DECISION_RECORD && !records) {
                block = RECORDS + block;
            }
            var inclusion = Inclusion.INCLUDED;
            if (bytes(block) > left) {
                complete = false;
                block = item.rank() == ContextSelection.ROOT_STANDARDS ? cut(item, left) : null;
                inclusion = block == null ? Inclusion.LEFT_OUT : Inclusion.CUT;
            }
            if (block != null) {
                body.append(block);
                left -= bytes(block);
                records |= item.rank() == ContextSelection.DECISION_RECORD;
            }
            parts.add(new Part(item.path(), item.rank(), item.size(), item.sha256(), inclusion));
        }
        return new Filled(body.toString(), parts, complete);
    }

    private static String block(Material item) {
        return switch (item.rank()) {
            case ContextSelection.MAP -> "## Map of the repository\n" + line(item.text());
            case ContextSelection.DECISION_RECORD -> "- " + item.path()
                    + (item.text().isEmpty() ? "" : ": " + item.text())
                    + (item.altered() ? " (altered by the change under work)" : "") + "\n";
            default -> header(item) + line(item.text());
        };
    }

    private static String header(Material item) {
        return "## " + item.path() + "\n" + (item.altered() ? ALTERED : "");
    }

    /** The beginning of a standards file up to the end of a line, or null if not even one line fits. */
    private static String cut(Material item, int left) {
        var header = header(item);
        var room = left - bytes(header) - bytes(CUT);
        var end = 0;
        var used = 0;
        var text = item.text();
        for (var newline = text.indexOf('\n'); newline >= 0; newline = text.indexOf('\n', end)) {
            used += bytes(text.substring(end, newline + 1));
            if (used > room) {
                break;
            }
            end = newline + 1;
        }
        return end == 0 ? null : header + text.substring(0, end) + CUT;
    }

    /** At most 50 paths, as far as they fit what is kept free for them, and the number of the others. */
    private static String leftOut(List<Part> parts) {
        var paths = parts.stream()
                .filter(part -> part.inclusion() == Inclusion.LEFT_OUT)
                .map(part -> part.path().equals(MAP_PATH) ? "the map of the repository" : part.path())
                .toList();
        if (paths.isEmpty()) {
            return "";
        }
        var list = new StringBuilder(LEFT_OUT);
        var left = LIST_BYTES - bytes(LEFT_OUT) - MORE_BYTES;
        var listed = 0;
        for (var path : paths) {
            var line = "- " + path + "\n";
            if (listed == MAX_LISTED || bytes(line) > left) {
                break;
            }
            list.append(line);
            left -= bytes(line);
            listed++;
        }
        if (listed < paths.size()) {
            list.append("and ").append(paths.size() - listed).append(" more\n");
        }
        return list.toString();
    }

    private static String line(String text) {
        return text.isEmpty() || text.endsWith("\n") ? text : text + "\n";
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
