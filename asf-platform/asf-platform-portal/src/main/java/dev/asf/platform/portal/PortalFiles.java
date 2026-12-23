package dev.asf.platform.portal;

import java.nio.file.Files;
import java.nio.file.Path;

/** The directory with the built portal, or none: then the process works without it. */
public final class PortalFiles {

    private final Path directory;

    private PortalFiles(Path directory) {
        this.directory = directory;
    }

    /** {@code setting} is empty for no portal. Fails if it names something other than a built portal. */
    public static PortalFiles of(String setting) {
        if (setting.isBlank()) {
            return new PortalFiles(null);
        }
        var directory = Path.of(setting).toAbsolutePath().normalize();
        if (!Files.isRegularFile(directory.resolve("index.html"))) {
            throw new IllegalStateException(
                    "ASF_PORTAL_DIR (asf.portal.dir) names %s, which has no index.html: it must be the built portal"
                            .formatted(directory));
        }
        return new PortalFiles(directory);
    }

    public boolean served() {
        return directory != null;
    }

    Path directory() {
        return directory;
    }
}
