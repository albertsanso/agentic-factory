package dev.asf.preview.adapter.web;

import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.ApplicationResponse;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.Route;
import dev.asf.preview.core.application.entervisit.EnterVisitCommand;
import dev.asf.preview.core.application.routevisit.RouteVisitCommand;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Everything that arrives on the port of previews, and nothing else: it goes on to the API or the portal never, and a
 * request on another port never comes here. Only the server library reads HTTP of the browser, and what goes to the
 * application is built anew from its parts. No database connection is held while an answer streams.
 */
public class PreviewFilter implements Filter {

    static final String ENTER = "/.asf-preview/enter";
    static final int MAX_BODY = 20 * 1024 * 1024;

    private static final Logger LOG = LoggerFactory.getLogger(PreviewFilter.class);

    private final IntSupplier port;
    private final PreviewHosts hosts;
    private final CommandBus commands;
    private final SandboxApi sandboxes;

    public PreviewFilter(IntSupplier port, PreviewHosts hosts, CommandBus commands, SandboxApi sandboxes) {
        this.port = port;
        this.hosts = hosts;
        this.commands = commands;
        this.sandboxes = sandboxes;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request.getLocalPort() != port.getAsInt()) {
            chain.doFilter(request, response);
            return;
        }
        serve((HttpServletRequest) request, (HttpServletResponse) response);
    }

    private void serve(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var workItem = hosts.workItem(request.getServerName()).orElse(null);
        if (workItem == null) {
            denied(response);
            return;
        }
        if (request.getRequestURI().equals(ENTER)) {
            enter(workItem, request, response);
            return;
        }
        var cookie = cookie(request);
        if (cookie == null) {
            denied(response);
            return;
        }
        var route = (Route) commands.push(new RouteVisitCommand(workItem, cookie)).getResponse();
        switch (route.state()) {
            case DENIED -> denied(response);
            case STARTING -> page(response, 503, "The preview is starting. Load this page again in a moment.");
            case FAILED -> page(response, 502, "The preview has failed. The factory says why.");
            case ENDED -> page(response, 404, "The preview has ended. It can be started again in the factory.");
            case RUNNING -> pass(route, request, response);
        }
    }

    private String cookieName() {
        // With https, a name that no other host can set.
        return hosts.secure() ? "__Host-asf_preview" : "asf_preview";
    }

    /** The one cookie of the visit; null without one, or with two, of which another host set one. */
    private String cookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        var values = Arrays.stream(request.getCookies())
                .filter(cookie -> cookie.getName().equals(cookieName()))
                .map(cookie -> cookie.getValue())
                .toList();
        return values.size() == 1 ? values.getFirst() : null;
    }

    private void enter(WorkItemId workItem, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        var ticket = request.getParameter("ticket");
        var entered = ticket == null || !request.getMethod().equals("GET")
                ? null
                : commands.push(new EnterVisitCommand(workItem, ticket));
        if (entered == null || !entered.isSuccess()) {
            denied(response);
            return;
        }
        response.addHeader(
                "Set-Cookie",
                "%s=%s; Path=/; HttpOnly; SameSite=Lax%s"
                        .formatted(cookieName(), entered.getResponse(), hosts.secure() ? "; Secure" : ""));
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setStatus(303);
        response.setHeader("Location", "/");
    }

    private void pass(Route route, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getHeader("Upgrade") != null) {
            page(response, 501, "A preview passes requests and answers, and no other protocol such as WebSockets.");
            return;
        }
        if (request.getHeader("Service-Worker") != null) {
            // It would answer without asking the factory, also after the preview ended.
            page(response, 403, "A preview has no service worker.");
            return;
        }
        var body = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) {
            page(response, 413, "The request is too large for a preview.");
            return;
        }
        var query = request.getQueryString();
        var path = request.getRequestURI() + (query == null ? "" : "?" + query);
        var headers = PreviewHeaders.request(
                request.getHeaderNames(), request::getHeaders, request.getHeader("Host"), hosts.scheme());
        ApplicationResponse answer;
        try {
            answer = sandboxes.request(
                    new SandboxId(route.sandbox(), route.attempt()),
                    new ApplicationRequest(request.getMethod(), path, headers, body));
        } catch (SandboxException e) {
            LOG.debug("The preview did not answer: {}", e.getMessage());
            page(response, 502, "The application did not answer.");
            return;
        }
        try (answer) {
            response.setStatus(answer.status());
            PreviewHeaders.response(answer.headers())
                    .forEach(header -> response.addHeader(header.name(), header.value()));
            response.addHeader("Content-Security-Policy", PreviewHeaders.POLICY);
            response.setHeader("Cache-Control", "no-store");
            if (route.firstSight()) {
                response.addHeader("Clear-Site-Data", "\"cache\", \"storage\"");
            }
            var out = response.getOutputStream();
            var buffer = new byte[64 * 1024];
            for (var read = answer.body().read(buffer); read >= 0; read = answer.body().read(buffer)) {
                out.write(buffer, 0, read);
                out.flush();
            }
        }
    }

    /** The same answer, byte for byte, whatever is missing: an address reveals nothing. */
    private static void denied(HttpServletResponse response) throws IOException {
        page(response, 404, "No preview is open here for you. It may have ended. Open it from the factory.");
    }

    private static void page(HttpServletResponse response, int status, String text) throws IOException {
        var page = ("<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><title>Preview</title><p>" + text
                        + "</p></html>")
                .getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.setContentType("text/html;charset=utf-8");
        response.setContentLength(page.length);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getOutputStream().write(page);
    }
}
