package dev.asf.controlplane;

import dev.asf.knowledge.core.DeclaredArtifactType;
import dev.asf.knowledge.core.InvalidArtifactTypeException;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads {@code <type>/<version>.json}, a JSON Schema, for every version of every type. Whether it is one, and
 * whether a published version changed, is checked when the types are published.
 */
final class ArtifactTypeFiles {

    private static final String EXTENSION = ".json";

    private ArtifactTypeFiles() {}

    static List<DeclaredArtifactType> read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new NoSuchFileException(
                    directory.toAbsolutePath().toString(), null, "the directory of the artifact types is missing");
        }
        var declared = new ArrayList<DeclaredArtifactType>();
        for (var type : entries(directory)) {
            if (!Files.isDirectory(type)) {
                throw new InvalidArtifactTypeException(
                        "%s: a type holds one file per version, such as 1.0.0.json, in a folder of its name"
                                .formatted(type));
            }
            for (var file : entries(type)) {
                var name = file.getFileName().toString();
                if (!Files.isRegularFile(file) || !name.endsWith(EXTENSION)) {
                    throw new InvalidArtifactTypeException(
                            "%s: a version of a type is a file such as 1.0.0.json".formatted(file));
                }
                declared.add(new DeclaredArtifactType(
                        file.toString(),
                        type.getFileName().toString(),
                        name.substring(0, name.length() - EXTENSION.length()),
                        text(file)));
            }
        }
        return declared;
    }

    private static String text(Path file) throws IOException {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(file)))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new InvalidArtifactTypeException("%s: not valid UTF-8".formatted(file));
        }
    }

    /** Sorted, without hidden files. */
    private static List<Path> entries(Path directory) throws IOException {
        var entries = new ArrayList<Path>();
        try (var found = Files.newDirectoryStream(
                directory, entry -> !entry.getFileName().toString().startsWith("."))) {
            found.forEach(entries::add);
        }
        entries.sort(null);
        return entries;
    }
}
