package dev.asf.execution.api;

import java.util.List;

/**
 * The JSON heads of a request to an application and of its answer between the execution service and its client. Each
 * message is the length of the head in four bytes, the head, and the body as it is.
 */
public final class ApplicationWire {

    public record RequestHead(String method, String path, List<HttpHeader> headers) {}

    public record ResponseHead(int status, List<HttpHeader> headers) {}

    private ApplicationWire() {}
}
