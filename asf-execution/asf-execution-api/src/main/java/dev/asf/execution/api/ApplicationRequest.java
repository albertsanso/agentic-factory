package dev.asf.execution.api;

import java.util.List;

/** {@code path} begins with a slash and includes the query. */
public record ApplicationRequest(String method, String path, List<HttpHeader> headers, byte[] body) {

    public ApplicationRequest {
        headers = headers == null ? List.of() : List.copyOf(headers);
        body = body == null ? new byte[0] : body;
    }
}
