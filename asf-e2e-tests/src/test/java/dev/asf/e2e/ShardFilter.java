package dev.asf.e2e;

import java.lang.reflect.Method;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.PostDiscoveryFilter;

/**
 * With {@code -Dasf.shard=2/4}, leaves only the second quarter of the test methods, so that {@code scripts/verify.sh}
 * can run the tests of one class side by side, each shard with its own factory. A class that is left without a test
 * starts nothing. Every method is in exactly one shard. Without the property nothing is left out.
 */
public final class ShardFilter implements PostDiscoveryFilter {

    @Override
    public FilterResult apply(TestDescriptor descriptor) {
        var shard = System.getProperty("asf.shard");
        if (shard == null || shard.isBlank() || !(descriptor.getSource().orElse(null) instanceof MethodSource source)) {
            return FilterResult.included("not sharded");
        }
        var parts = shard.split("/");
        int number = Integer.parseInt(parts[0]);
        int count = Integer.parseInt(parts[1]);
        if (number < 1 || number > count) {
            throw new IllegalArgumentException("asf.shard is <number>/<count>, not " + shard);
        }
        return FilterResult.includedIf(shardOf(source.getJavaClass(), source.getMethodName(), count) == number - 1);
    }

    /** The methods of a class in turn, starting at a shard of its own so that classes with one test spread too. */
    private static int shardOf(Class<?> type, String method, int count) {
        var methods = Arrays.stream(type.getDeclaredMethods())
                .filter(candidate -> AnnotationSupport.isAnnotated(candidate, Test.class))
                .map(Method::getName)
                .sorted()
                .toList();
        // A method that is not a plain @Test, such as a parameterized one, goes with its class.
        return Math.floorMod(type.getName().hashCode() + Math.max(0, methods.indexOf(method)), count);
    }
}
