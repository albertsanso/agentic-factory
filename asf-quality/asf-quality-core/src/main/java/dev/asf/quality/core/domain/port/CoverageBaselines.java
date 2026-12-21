package dev.asf.quality.core.domain.port;

import dev.asf.quality.core.domain.model.LineCount;
import java.util.Optional;

/** The total coverage of base commits, so that each is measured once per repository, commit and command. */
public interface CoverageBaselines {

    Optional<LineCount> find(String repository, String commit, String command);

    /** Keeps the first one that is saved. */
    void save(String repository, String commit, String command, LineCount total);
}
