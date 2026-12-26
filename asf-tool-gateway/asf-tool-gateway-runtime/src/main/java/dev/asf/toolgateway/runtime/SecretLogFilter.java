package dev.asf.toolgateway.runtime;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.helpers.MessageFormatter;

/**
 * Drops any log line that would hold a credential of an external server. Libraries may log what was sent or received,
 * at whatever level somebody switches on, and a server may repeat its credential.
 */
final class SecretLogFilter extends TurboFilter {

    private final List<String> secrets;

    private SecretLogFilter(List<String> secrets) {
        this.secrets = List.copyOf(secrets);
    }

    static void install(List<String> secrets) {
        if (secrets.isEmpty() || !(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) {
            return;
        }
        var filter = new SecretLogFilter(secrets);
        filter.setContext(context);
        filter.start();
        context.addTurboFilter(filter);
    }

    @Override
    public FilterReply decide(
            Marker marker, Logger logger, Level level, String format, Object[] params, Throwable throwable) {
        if (format == null) {
            return FilterReply.NEUTRAL;
        }
        // Formatting is not for nothing: only lines that the logger would write are looked at.
        if (level.toInt() < logger.getEffectiveLevel().toInt()) {
            return FilterReply.NEUTRAL;
        }
        if (holdsSecret(MessageFormatter.arrayFormat(format, params).getMessage())) {
            return FilterReply.DENY;
        }
        var cause = throwable;
        if (cause == null && params != null && params.length > 0 && params[params.length - 1] instanceof Throwable last) {
            cause = last;
        }
        for (int depth = 0; cause != null && depth < 20; depth++, cause = cause.getCause()) {
            if (holdsSecret(String.valueOf(cause))) {
                return FilterReply.DENY;
            }
        }
        return FilterReply.NEUTRAL;
    }

    private boolean holdsSecret(String text) {
        return text != null && secrets.stream().anyMatch(text::contains);
    }
}
