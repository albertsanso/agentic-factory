package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.model.ReleaseItem;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.Statement;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Names what approvers sign: version, commits, work items, changes from outside, criteria with their tests,
 * statements, notes, builds and the hash of the audit pack.
 */
public final class ReleaseDigest {

    private final StringBuilder content = new StringBuilder();

    private ReleaseDigest() {}

    /** {@code auditPack} is the hash of the manifest of the audit pack, or null without one. */
    public static String of(Release release, List<ReleaseItem> items, String auditPack) {
        var digest = new ReleaseDigest();
        digest.add(release.project(), release.number(), release.version(), release.notes(), auditPack);
        release.ranges().stream().filter(range -> !range.nothingNew()).forEach(digest::range);
        items.forEach(digest::item);
        release.statements().forEach(digest::statement);
        return digest.sha256();
    }

    private void range(ReleaseRange range) {
        add("range", range.repository(), range.from(), range.head());
        var contents = range.contents() == null
                ? new ReleaseContents(List.of(), List.of(), List.of())
                : range.contents();
        contents.work().forEach(work -> add("work", work.workItemId().value(), work.pullRequest(), list(work.commits())));
        contents.outside().forEach(other -> add(
                "outside", other.pullRequest(), other.commit(), other.title(), other.author(), list(other.commits())));
        if (range.build() != null) {
            add("build", range.build().state(), list(range.build().failed()));
        }
    }

    private void item(ReleaseItem item) {
        var requirement = item.requirement();
        add(
                "item",
                item.workItemId().value(),
                item.title(),
                requirement == null ? null : requirement.number(),
                requirement == null ? null : requirement.version(),
                requirement == null ? null : requirement.title(),
                item.urgentReason());
        item.criteria().forEach(criterion -> add(
                "criterion", criterion.id(), criterion.text(), criterion.covered(), list(criterion.tests())));
    }

    private void statement(Statement statement) {
        add("statement", statement.id(), statement.author(), statement.at(), statement.text(), list(statement.covers()));
    }

    /** Each value carries its length, so that no two contents are written alike. */
    private void add(Object... values) {
        for (var value : values) {
            var text = value == null ? null : value.toString();
            content.append(text == null ? "-" : text.length() + ":" + text).append('|');
        }
        content.append('\n');
    }

    private static String list(List<String> values) {
        var joined = new ReleaseDigest();
        joined.add(values.toArray());
        return joined.content.toString();
    }

    private String sha256() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(content.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
