package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.PackFile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The files of audit packs. They are only ever added: none is changed or removed. */
public interface AuditPackRepository {

    /** Joins the transaction of the caller, so that a pack and what it is about are stored together. */
    void add(UUID pack, String project, int number, List<PackFile> files);

    /** The names of the files of a pack, in their order. */
    List<String> names(UUID pack);

    Optional<byte[]> read(UUID pack, String name);
}
