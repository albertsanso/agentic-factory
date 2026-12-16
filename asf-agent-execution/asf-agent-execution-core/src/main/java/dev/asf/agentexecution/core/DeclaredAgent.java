package dev.asf.agentexecution.core;

/**
 * What the files of one version folder hold, unchecked. {@code role} and {@code version} are the names of the
 * folders, {@code settings} is what the settings file holds as maps, lists and values, or null without the file,
 * and {@code prompt} is null without its file. {@code contentHash} identifies the content of both files.
 */
public record DeclaredAgent(
        String folder, String role, String version, Object settings, String prompt, String contentHash) {}
