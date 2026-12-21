package dev.asf.execution.core.application.readsandboxfile;

import dev.asf.execution.core.SandboxService;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ReadSandboxFileQueryHandler extends DomainQueryHandler<ReadSandboxFileQuery, byte[]> {

    private final SandboxService sandboxes;

    public ReadSandboxFileQueryHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainQueryResponse<byte[]> handle(ReadSandboxFileQuery query) {
        return sandboxes
                .readFile(query.key(), query.path())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
