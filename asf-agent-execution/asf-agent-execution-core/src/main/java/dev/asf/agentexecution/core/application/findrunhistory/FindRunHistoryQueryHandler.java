package dev.asf.agentexecution.core.application.findrunhistory;

import dev.asf.agentexecution.core.ArtifactNames;
import dev.asf.agentexecution.core.RunHistoryReport;
import dev.asf.agentexecution.core.domain.port.RunHistoryReader;
import dev.asf.knowledge.api.ArtifactRecord;
import dev.asf.knowledge.api.ArtifactStore;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** The runs come from the run records and the artifacts from the artifact store, matched by the run that made them. */
public class FindRunHistoryQueryHandler extends DomainQueryHandler<FindRunHistoryQuery, RunHistoryReport> {

    private static final List<String> TYPES =
            Stream.concat(ArtifactNames.REPORTS.stream(), Stream.of(
                            ArtifactNames.SPECIFICATION, ArtifactNames.PLAN, ArtifactNames.CHANGE_SET,
                            ArtifactNames.TASK_CHANGE_SET))
                    .toList();

    private final RunHistoryReader reader;
    private final ArtifactStore artifacts;

    public FindRunHistoryQueryHandler(RunHistoryReader reader, ArtifactStore artifacts) {
        this.reader = reader;
        this.artifacts = artifacts;
    }

    @Override
    public DomainQueryResponse<RunHistoryReport> handle(FindRunHistoryQuery query) {
        var produced = artifacts.all(query.workItemId(), TYPES).stream()
                .map(stored -> stored.record())
                .filter(record -> record.runId() != null)
                .toList();
        var runs = new ArrayList<RunHistoryReport.Run>();
        for (var run : reader.runsOf(query.workItemId())) {
            runs.add(run.withArtifacts(produced.stream()
                    .filter(record -> run.runId().equals(record.runId()))
                    .map(FindRunHistoryQueryHandler::artifact)
                    .toList()));
        }
        return DomainQueryResponse.sucessResponse(new RunHistoryReport(runs));
    }

    private static RunHistoryReport.Artifact artifact(ArtifactRecord record) {
        return new RunHistoryReport.Artifact(
                record.id(), record.type(), record.version(), record.attempt(), record.sha256(), record.size(),
                record.createdAt());
    }
}
