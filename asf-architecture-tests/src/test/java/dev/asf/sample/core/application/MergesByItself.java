package dev.asf.sample.core.application;

import dev.asf.changedelivery.core.domain.port.SourceHost;

/** Asks the platform to merge, which only the look at a pull request may do. */
public class MergesByItself {

    public void merge(SourceHost host) {
        host.merge(null, "acme/demo", 1, "head", "merge", "title", "message");
    }
}
