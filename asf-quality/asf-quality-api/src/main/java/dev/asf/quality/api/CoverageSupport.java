package dev.asf.quality.api;

/** Which repositories the factory can measure the coverage of, for work that is judged by it. */
public interface CoverageSupport {

    boolean measures(String repository);
}
