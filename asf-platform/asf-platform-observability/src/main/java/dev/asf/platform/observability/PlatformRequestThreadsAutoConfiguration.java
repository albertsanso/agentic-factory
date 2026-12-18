package dev.asf.platform.observability;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Tomcat serves requests on its own pool of platform threads, even with {@code spring.threads.virtual.enabled}, which
 * stays on for scheduled and asynchronous tasks.
 *
 * <p>A virtual thread that blocks while the JVM loads a class for it stays pinned to its carrier. The first requests to
 * a process load many classes at once; when every carrier was pinned that way, the thread holding the lock of the
 * class loader could not get one back, and the process froze. Platform threads need no carrier.
 */
@AutoConfiguration
@ConditionalOnClass(ConfigurableTomcatWebServerFactory.class)
class PlatformRequestThreadsAutoConfiguration {

    @Bean
    WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory> platformRequestThreads() {
        return new PlatformRequestThreads();
    }

    /** Runs after the customizer that installs virtual threads, and takes its executor away again. */
    static final class PlatformRequestThreads
            implements WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory>, Ordered {

        @Override
        public void customize(ConfigurableTomcatWebServerFactory factory) {
            // Without an executor of its own, Tomcat creates its pool of platform threads when it starts.
            factory.addProtocolHandlerCustomizers(handler -> handler.setExecutor(null));
        }

        @Override
        public int getOrder() {
            return Ordered.LOWEST_PRECEDENCE;
        }
    }
}
