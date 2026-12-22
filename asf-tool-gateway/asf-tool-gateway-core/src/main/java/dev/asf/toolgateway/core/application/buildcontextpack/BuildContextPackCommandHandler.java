package dev.asf.toolgateway.core.application.buildcontextpack;

import dev.asf.agentexecution.api.ContextPackLedger;
import dev.asf.agentexecution.api.ContextPackReport;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.ContextPacker;
import dev.asf.toolgateway.core.ContextPacker.Material;
import dev.asf.toolgateway.core.ContextSelection;
import dev.asf.toolgateway.core.ContextUnreadableException;
import dev.asf.toolgateway.core.domain.model.SourceFile;
import dev.asf.toolgateway.core.domain.port.RunSource;
import dev.asf.toolgateway.core.domain.port.RunSources;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads, selects, records and answers. A run whose grant sets no limit gets nothing, and its sandbox is not
 * touched. Throws if the pack cannot be recorded, so that no agent works with a pack that was not.
 */
public class BuildContextPackCommandHandler extends DomainCommandHandler<BuildContextPackCommand> {

    private static final Logger log = LoggerFactory.getLogger(BuildContextPackCommandHandler.class);

    private static final int MAX_TITLE_CHARS = 200;

    private final RunSources sources;
    private final ContextPackLedger ledger;
    private final ContextPacker packer = new ContextPacker();

    public BuildContextPackCommandHandler(RunSources sources, ContextPackLedger ledger) {
        this.sources = sources;
        this.ledger = ledger;
    }

    @Override
    public DomainCommandResponse handle(BuildContextPackCommand command) {
        var grant = command.grant();
        if (grant.contextTokens() == 0) {
            return DomainCommandResponse.successResponse("");
        }
        String commit = null;
        try {
            var source = sources.open(grant);
            commit = source.commit();
            var pack = packer.pack(commit, grant.contextTokens(), material(source, command.task()));
            record(grant, commit, pack.tokens(), pack.parts(), null);
            return DomainCommandResponse.successResponse(pack.text());
        } catch (ContextUnreadableException e) {
            log.warn("Run {} attempt {} goes on without a context pack: {}",
                    grant.runId(), grant.attempt(), e.getMessage());
            record(grant, commit, 0, List.of(), e.getMessage());
            return DomainCommandResponse.successResponse("");
        }
    }

    private void record(
            RunGrant grant, String commit, int tokens, List<ContextPackReport.Part> parts, String reason) {
        var report = new ContextPackReport(grant.runId(), grant.attempt(), commit, tokens, parts, reason);
        if (!ledger.record(report)) {
            throw new IllegalStateException("The run has ended or moved to another worker");
        }
    }

    private static List<Material> material(RunSource source, String task) {
        var files = source.files();
        var changed = source.changedPaths();
        var selected = ContextSelection.select(files, changed, task);
        var contents = source.read(selected.stream().map(ContextSelection.Candidate::path).toList());
        var material = new ArrayList<Material>();
        var mapped = false;
        for (var candidate : selected) {
            if (!mapped && candidate.rank() > ContextSelection.MAP) {
                material.add(map(files));
                mapped = true;
            }
            var file = contents.get(candidate.path());
            material.add(new Material(
                    candidate.path(),
                    candidate.rank(),
                    file.size(),
                    file.sha256(),
                    candidate.rank() == ContextSelection.DECISION_RECORD ? title(file) : file.text(),
                    changed.contains(candidate.path())));
        }
        if (!mapped) {
            material.add(map(files));
        }
        return material;
    }

    private static Material map(List<String> files) {
        var map = ContextSelection.map(files);
        var bytes = map.getBytes(StandardCharsets.UTF_8);
        try {
            var sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new Material(ContextPacker.MAP_PATH, ContextSelection.MAP, bytes.length, sha256, map, false);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The first heading, or nothing. */
    private static String title(SourceFile record) {
        return record.text().lines()
                .filter(line -> line.matches("#{1,6}\\s+\\S.*"))
                .map(line -> line.replaceFirst("#+\\s+", "").strip())
                .map(title -> title.length() > MAX_TITLE_CHARS ? title.substring(0, MAX_TITLE_CHARS) : title)
                .findFirst()
                .orElse("");
    }
}
