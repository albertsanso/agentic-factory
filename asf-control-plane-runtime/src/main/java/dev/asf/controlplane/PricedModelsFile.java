package dev.asf.controlplane;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The names of the models in the price list, the keys under {@code models}. The prices themselves are read and
 * checked by the LLM gateway.
 */
final class PricedModelsFile {

    private PricedModelsFile() {}

    static Set<String> read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new NoSuchFileException(file.toAbsolutePath().toString(), null, "the price list is missing");
        }
        Object content = new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file));
        if (content instanceof Map<?, ?> list && list.get("models") instanceof Map<?, ?> models) {
            return models.keySet().stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        }
        throw new IllegalStateException("%s: there is no list of models".formatted(file.toAbsolutePath()));
    }
}
