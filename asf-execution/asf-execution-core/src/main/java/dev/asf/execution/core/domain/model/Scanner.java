package dev.asf.execution.core.domain.model;

import java.util.List;

/**
 * The image of the scanners and the hosts that it may reach, which are not those of the repository. {@code image} is
 * null if none is configured.
 */
public record Scanner(String image, List<String> egress) {

    public static final Scanner NONE = new Scanner(null, List.of());

    public Scanner {
        image = image == null || image.isBlank() ? null : image;
        egress = egress == null ? List.of() : List.copyOf(egress);
        // The same rules as for the list of a repository.
        new Repository("", "", egress);
    }
}
