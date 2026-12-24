package dev.asf.projectworkflow.api;

/** One setting of a project that changed, in words. A side that is null was not set. */
public record ProjectSettingChange(String setting, String from, String to) {}
