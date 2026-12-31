package dev.asf.workmanagement.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class IntentSimilarityTest {

    private static final String SAME = "Validate the IBAN checksum in the payment form";

    private record Pair(String name, boolean duplicate, String one, String other) {}

    @TestFactory
    Stream<DynamicTest> theLimitsTellTheLabelledPairsApart() throws IOException {
        var pairs = pairs();
        assertTrue(pairs.stream().anyMatch(Pair::duplicate) && !pairs.stream().allMatch(Pair::duplicate));
        // Which of the two came first makes no difference.
        return pairs.stream().map(pair -> DynamicTest.dynamicTest(pair.name(), () -> {
            assertEquals(pair.duplicate(), matches(pair.one(), pair.other()));
            assertEquals(pair.duplicate(), matches(pair.other(), pair.one()));
        }));
    }

    @Test
    void theBestThreeComeFirstAndTheNewestAmongEquals() {
        var weaker = work("Validate the IBAN checksum of refunds and orders", 9);
        var old = work("Validate the checksum of the IBAN in the payment form of the shop", 1);
        var recent = work("Payment form of the shop: validate the checksum of the IBAN", 2);
        var same = work(SAME, 0);

        assertEquals(
                List.of(same, recent, old), IntentSimilarity.matches(SAME, List.of(weaker, old, same, recent)));
        assertEquals(List.of(old, weaker), IntentSimilarity.matches(SAME, List.of(weaker, old)));
    }

    @Test
    void withoutOpenWorkNothingMatches() {
        assertEquals(List.of(), IntentSimilarity.matches(SAME, List.of()));
    }

    private static boolean matches(String text, String open) {
        return !IntentSimilarity.matches(text, List.of(work(open, 0))).isEmpty();
    }

    private static OpenWork work(String text, long second) {
        return new OpenWork(
                new WorkItemId(UUID.randomUUID()), "title", text, WorkItemStatus.IN_PROGRESS, "implement",
                new WorkflowRef("simple", "1.2.0"), "ann", Instant.ofEpochSecond(second));
    }

    private static List<Pair> pairs() throws IOException {
        try (var file = IntentSimilarityTest.class.getResourceAsStream("/similar-intents.txt")) {
            var pairs = new ArrayList<Pair>();
            var blocks = new String(file.readAllBytes(), StandardCharsets.UTF_8).split("(?m)^=== ");
            for (var block : Arrays.asList(blocks).subList(1, blocks.length)) {
                var name = block.lines().findFirst().orElseThrow();
                var texts = block.substring(name.length()).split("(?m)^---$");
                assertEquals(2, texts.length, name);
                assertTrue(name.startsWith("duplicate: ") || name.startsWith("different: "), name);
                pairs.add(new Pair(name, name.startsWith("duplicate"), texts[0].strip(), texts[1].strip()));
            }
            return pairs;
        }
    }
}
