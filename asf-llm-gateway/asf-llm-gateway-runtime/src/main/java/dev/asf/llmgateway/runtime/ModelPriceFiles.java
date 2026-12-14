package dev.asf.llmgateway.runtime;

import dev.asf.llmgateway.core.domain.model.ModelPrice;
import dev.asf.llmgateway.core.domain.model.PriceList;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.yaml.snakeyaml.Yaml;

/** Reads the price list: under {@code models}, the five prices of each model. */
final class ModelPriceFiles {

    private ModelPriceFiles() {}

    static PriceList read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new NoSuchFileException(file.toAbsolutePath().toString(), null, "the price list is missing");
        }
        Map<String, Map<String, Map<String, Number>>> content = new Yaml().load(Files.readString(file));
        var prices = new HashMap<String, ModelPrice>();
        content.get("models").forEach((model, price) -> prices.put(
                model,
                new ModelPrice(
                        decimal(price, "input"),
                        decimal(price, "cache-write-5m"),
                        decimal(price, "cache-write-1h"),
                        decimal(price, "cache-read"),
                        decimal(price, "output"))));
        return new PriceList(prices);
    }

    /** Through the text of the number, not the binary fraction that stands for it. */
    private static BigDecimal decimal(Map<String, Number> price, String name) {
        var value = price.get(name);
        return value == null ? null : new BigDecimal(value.toString());
    }
}
