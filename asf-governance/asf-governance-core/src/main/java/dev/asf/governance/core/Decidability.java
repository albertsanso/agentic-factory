package dev.asf.governance.core;

import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

/** The roles for which a person can decide a gate now, or, if there is none, why not: {@code rejection} or null. */
public record Decidability(SortedSet<String> roles, GateRejection rejection) {

    public Decidability {
        roles = Collections.unmodifiableSortedSet(new TreeSet<>(roles));
        if (roles.isEmpty() == (rejection == null)) {
            throw new IllegalArgumentException("Either roles or a rejection");
        }
    }

    public static Decidability refused(GateRejection rejection) {
        return new Decidability(new TreeSet<>(), rejection);
    }
}
