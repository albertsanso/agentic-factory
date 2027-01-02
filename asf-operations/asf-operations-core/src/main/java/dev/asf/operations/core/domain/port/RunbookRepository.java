package dev.asf.operations.core.domain.port;

import dev.asf.operations.core.domain.model.Runbook;
import java.util.List;
import java.util.Optional;

public interface RunbookRepository {

    Optional<Runbook> find(String name, String version);

    /** By name and version. */
    List<Runbook> all();

    /** False if the version is there already. */
    boolean add(Runbook runbook);

    /** Stores the approval of one that has none. */
    void approve(Runbook runbook);
}
