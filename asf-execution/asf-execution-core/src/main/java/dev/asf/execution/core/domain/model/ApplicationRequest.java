package dev.asf.execution.core.domain.model;

import java.util.List;

public record ApplicationRequest(String method, String path, List<Header> headers, byte[] body) {

    public ApplicationRequest {
        headers = headers == null ? List.of() : List.copyOf(headers);
        body = body == null ? new byte[0] : body;
    }
}
