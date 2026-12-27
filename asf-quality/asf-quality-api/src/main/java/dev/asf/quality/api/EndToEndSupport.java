package dev.asf.quality.api;

/** Which repositories the factory can run end-to-end tests of, for work that is judged by them. */
public interface EndToEndSupport {

    boolean testsEndToEnd(String repository);
}
