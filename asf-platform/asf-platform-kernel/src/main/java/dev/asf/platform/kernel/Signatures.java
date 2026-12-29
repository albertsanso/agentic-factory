package dev.asf.platform.kernel;

/**
 * The confirmations by password that people ask for before they sign a decision. Whoever takes a decision that needs a
 * signature redeems the confirmation here; a core never sees a password.
 */
public interface Signatures {

    /**
     * Takes the confirmation, which counts once. False if it was not given to this person for this subject and content,
     * was used before or is too old.
     */
    boolean redeem(String confirmation, String person, String subject, String digest);

    /** The subject of a decision about a gate. */
    static String gate(Object gateId) {
        return "gate:" + gateId;
    }

    /** The subject of a decision about the scope of an iteration. */
    static String scope(String project, int iteration) {
        return "scope:" + project + "/" + iteration;
    }

    /** The subject of a decision about a change of the scope of an iteration. */
    static String scopeChange(String project, int iteration, int change) {
        return scope(project, iteration) + "/" + change;
    }

    /** The subject of a decision about a release. */
    static String release(String project, int number) {
        return "release:" + project + "/" + number;
    }
}
