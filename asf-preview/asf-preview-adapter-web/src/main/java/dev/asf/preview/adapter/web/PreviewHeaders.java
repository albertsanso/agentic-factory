package dev.asf.preview.adapter.web;

import dev.asf.execution.api.HttpHeader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** What passes between the browser and the application of a preview. */
final class PreviewHeaders {

    /** A page can load from and send to its own origin only, is in no frame and submits forms only to itself. */
    static final String POLICY = "default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval'; "
            + "frame-ancestors 'none'; form-action 'self'; base-uri 'self'";

    private static final Set<String> CONNECTION = Set.of(
            "connection", "content-length", "expect", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade");

    /** Cookies of the factory: none of them reaches an application, and none of an application takes their place. */
    private static final Set<String> FACTORY =
            Set.of("asf_session", "asf_preview", "__host-asf_preview", "__host-asf_session");

    /** What the factory writes itself. */
    private static final Set<String> NOT_OF_AN_APPLICATION =
            Set.of("cache-control", "expires", "pragma", "alt-svc", "service-worker-allowed", "set-cookie");

    private PreviewHeaders() {}

    static List<HttpHeader> request(Enumeration<String> names, java.util.function.Function<String, Enumeration<String>> values,
            String host, String scheme) {
        var headers = new ArrayList<HttpHeader>();
        headers.add(new HttpHeader("Host", host));
        headers.add(new HttpHeader("X-Forwarded-Proto", scheme));
        while (names.hasMoreElements()) {
            var name = names.nextElement();
            var lower = name.toLowerCase(Locale.ROOT);
            if (lower.equals("host") || lower.startsWith("x-forwarded-") || lower.equals("forwarded")
                    || CONNECTION.contains(lower)) {
                continue;
            }
            for (var each = values.apply(name); each.hasMoreElements(); ) {
                var value = lower.equals("cookie") ? withoutFactoryCookies(each.nextElement()) : each.nextElement();
                if (!value.isEmpty()) {
                    headers.add(new HttpHeader(name, value));
                }
            }
        }
        return headers;
    }

    private static String withoutFactoryCookies(String cookies) {
        return Arrays.stream(cookies.split(";"))
                .map(String::strip)
                .filter(cookie -> !FACTORY.contains(name(cookie)))
                .collect(Collectors.joining("; "));
    }

    private static String name(String cookie) {
        var equals = cookie.indexOf('=');
        return (equals < 0 ? cookie : cookie.substring(0, equals)).strip().toLowerCase(Locale.ROOT);
    }

    /** The headers of an answer that are passed on, in their order. */
    static List<HttpHeader> response(List<HttpHeader> headers) {
        var passed = new ArrayList<HttpHeader>();
        for (var header : headers) {
            var lower = header.name().toLowerCase(Locale.ROOT);
            if (lower.equals("set-cookie")) {
                var cookie = cookie(header.value());
                if (cookie != null) {
                    passed.add(new HttpHeader(header.name(), cookie));
                }
            } else if (!CONNECTION.contains(lower) && !NOT_OF_AN_APPLICATION.contains(lower)) {
                passed.add(header);
            }
        }
        return passed;
    }

    /** Without {@code Domain}, so it applies to this address alone; null if it is named like one of the factory. */
    private static String cookie(String value) {
        var parts = value.split(";");
        if (FACTORY.contains(name(parts[0]))) {
            return null;
        }
        return Arrays.stream(parts)
                .filter(part -> !name(part).equals("domain"))
                .map(String::strip)
                .collect(Collectors.joining("; "));
    }
}
