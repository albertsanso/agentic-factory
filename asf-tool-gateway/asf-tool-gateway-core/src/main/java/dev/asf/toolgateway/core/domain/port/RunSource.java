package dev.asf.toolgateway.core.domain.port;

import dev.asf.toolgateway.core.domain.model.SourceFile;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One reading of the repository of a run, within one time limit. See {@link RunSources} for what it throws. */
public interface RunSource {

    /** The commit that the run starts from. */
    String commit();

    /** The paths of the regular files of that commit. Symbolic links are not among them. */
    List<String> files();

    /** The paths that the change under work touches, also of files that it adds or removes. */
    Set<String> changedPaths();

    /** The content that the commit holds under each of these paths, which are among {@link #files()}. */
    Map<String, SourceFile> read(List<String> paths);
}
