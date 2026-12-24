package dev.asf.governance.api;

/** For setting up projects: what the policy version asks of them that is active at that moment. */
public interface ActivePolicy {

    PolicyDemands demands();
}
