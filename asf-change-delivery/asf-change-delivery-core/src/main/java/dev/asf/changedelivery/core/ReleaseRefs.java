package dev.asf.changedelivery.core;

import java.util.regex.Pattern;

/** A commit or tag that a person names becomes part of an address of the platform. */
public final class ReleaseRefs {

    private static final Pattern REF = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+/-]{0,99}");

    private ReleaseRefs() {}

    public static String check(String ref) {
        if (ref == null || !REF.matcher(ref).matches() || ref.contains("..") || ref.contains("//")) {
            throw ReleaseRefusedException.invalid("'%s' is no commit or tag".formatted(ref));
        }
        return ref;
    }
}
