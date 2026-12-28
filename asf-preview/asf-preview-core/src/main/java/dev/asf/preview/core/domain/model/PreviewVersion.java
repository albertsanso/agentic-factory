package dev.asf.preview.core.domain.model;

/**
 * Which change a generation shows: the {@code digest} of the change that a gate shows or that was delivered, or the
 * {@code head} of the branch of a pull request that holds more than that. Exactly one of them is set.
 */
public record PreviewVersion(String digest, String head) {

    public PreviewVersion {
        if ((digest == null) == (head == null)) {
            throw new IllegalArgumentException("A version is a digest or a head");
        }
    }

    public static PreviewVersion ofChange(String digest) {
        return new PreviewVersion(digest, null);
    }

    public static PreviewVersion ofBranch(String head) {
        return new PreviewVersion(null, head);
    }

    /** As people read it. */
    public String label() {
        var value = digest != null ? digest : head;
        var shortened = value.substring(0, Math.min(12, value.length()));
        return (digest != null ? "change " : "commit ") + shortened;
    }
}
