package dev.asf.agentexecution.api;

import java.util.List;

/**
 * A draft of the notes of a release: each entry names the work items that it is about, by the IDs that the agent wrote.
 * All texts are what an agent wrote.
 */
public record ReleaseNotes(String summary, List<Section> sections) {

    public ReleaseNotes {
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
