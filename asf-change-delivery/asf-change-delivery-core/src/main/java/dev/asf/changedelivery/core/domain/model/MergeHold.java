package dev.asf.changedelivery.core.domain.model;

/**
 * Why a pull request is not merged at the moment: a code that programs know and the reason in words. {@code waiting}
 * says that it may pass by itself, so that nothing waits for a person because of it.
 */
public record MergeHold(String code, String detail, boolean waiting) {

    public MergeHold(String code, String detail) {
        this(code, detail, false);
    }
}
