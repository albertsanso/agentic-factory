package dev.asf.quality.core.domain.model;

import dev.asf.platform.kernel.Severity;

/**
 * One problem of a change. {@code category} is the check that found it, or what an agent called it; {@code line} is 0
 * for a whole file. A finding of a check of the factory has a {@code fingerprint}, by which a person can accept it;
 * {@code accepted} is null unless one did.
 */
public record Finding(
        Severity severity,
        String category,
        String rule,
        String path,
        int line,
        String problem,
        String consequence,
        String fingerprint,
        Acceptance accepted) {

    public Finding(
            Severity severity,
            String category,
            String rule,
            String path,
            int line,
            String problem,
            String consequence,
            String fingerprint) {
        this(severity, category, rule, path, line, problem, consequence, fingerprint, null);
    }

    public Finding accepted(Acceptance acceptance) {
        return new Finding(severity, category, rule, path, line, problem, consequence, fingerprint, acceptance);
    }
}
