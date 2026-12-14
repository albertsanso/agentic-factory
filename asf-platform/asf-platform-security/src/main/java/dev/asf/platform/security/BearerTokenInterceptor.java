package dev.asf.platform.security;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/** Sends the identity of this process with every call to one receiver. */
public final class BearerTokenInterceptor implements ClientHttpRequestInterceptor {

    /** A token is replaced this long before it expires, so that no call is sent with one that just did. */
    private static final Duration RENEWAL = Duration.ofMinutes(1);

    private final TokenIssuer issuer;
    private final ServiceName receiver;
    private final Clock clock;
    private TokenIssuer.Token token;

    public BearerTokenInterceptor(TokenIssuer issuer, ServiceName receiver, Clock clock) {
        this.issuer = issuer;
        this.receiver = receiver;
        this.clock = clock;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().setBearerAuth(token());
        return execution.execute(request, body);
    }

    private synchronized String token() {
        if (token == null || !clock.instant().isBefore(token.expiresAt().minus(RENEWAL))) {
            token = issuer.issue(receiver);
        }
        return token.value();
    }
}
