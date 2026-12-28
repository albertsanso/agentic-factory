package dev.asf.execution.api;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * The answer of an application: data of generated code. {@code body} arrives as the application sends it, and reading
 * it fails if the answer breaks off. It must be closed.
 */
public record ApplicationResponse(int status, List<HttpHeader> headers, InputStream body) implements AutoCloseable {

    public ApplicationResponse {
        headers = List.copyOf(headers);
    }

    @Override
    public void close() throws IOException {
        body.close();
    }
}
