package dev.asf.platform.security;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Repeats a call to another process that lost its connection or found nobody to answer it, as another replica may
 * answer. Only for calls that the receiver can get twice: one that failed may have been carried out.
 */
public final class RepeatedCall {

    /** Before the second and the third try: a proxy finds another replica in less. */
    private static final List<Duration> PAUSES = List.of(Duration.ofMillis(200), Duration.ofSeconds(1));

    /** What a proxy answers for a process that is gone, and a process that is about to stop. */
    private static final Set<Integer> NOBODY_THERE = Set.of(502, 503, 504);

    private RepeatedCall() {}

    /** The answer, or the exception of the last try. An answer that refuses the call is final. */
    public static <T> T of(Supplier<T> call) {
        for (var pause : PAUSES) {
            try {
                return call.get();
            } catch (RestClientException e) {
                if (!mayHelp(e)) {
                    throw e;
                }
                try {
                    Thread.sleep(pause);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
        return call.get();
    }

    private static boolean mayHelp(RestClientException e) {
        if (e instanceof RestClientResponseException answer) {
            return NOBODY_THERE.contains(answer.getStatusCode().value());
        }
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException) {
                // The caller has waited as long as it can already for a process that is there and does not answer.
                return cause instanceof HttpConnectTimeoutException
                        || !(cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException);
            }
        }
        return false;
    }
}
