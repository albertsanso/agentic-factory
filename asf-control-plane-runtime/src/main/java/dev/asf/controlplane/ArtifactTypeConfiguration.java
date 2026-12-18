package dev.asf.controlplane;

import dev.asf.knowledge.core.DeclaredArtifactType;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The artifact types of the files. With a wrong one the process does not start. {@code WorkflowConfiguration} publishes them. */
@Configuration
class ArtifactTypeConfiguration {

    record ArtifactTypeDeclarations(List<DeclaredArtifactType> definitions) {}

    /** The directory is taken as text: see {@code WorkflowConfiguration}. */
    @Bean
    ArtifactTypeDeclarations artifactTypeDeclarations(@Value("${asf.artifact-types-dir}") String directory)
            throws IOException {
        return new ArtifactTypeDeclarations(ArtifactTypeFiles.read(Path.of(directory)));
    }
}
