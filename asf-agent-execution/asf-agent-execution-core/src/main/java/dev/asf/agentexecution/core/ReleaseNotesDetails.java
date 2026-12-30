package dev.asf.agentexecution.core;

import java.util.List;

/** What an agent wrote as the notes of a release. */
public record ReleaseNotesDetails(String summary, List<Section> sections) {

    public ReleaseNotesDetails {
        sections = List.copyOf(sections);
    }

    public record Section(String title, List<Entry> entries) {

        public Section {
            entries = List.copyOf(entries);
        }
    }

    public record Entry(String text, List<String> workItems) {

        public Entry {
            workItems = List.copyOf(workItems);
        }
    }
}
