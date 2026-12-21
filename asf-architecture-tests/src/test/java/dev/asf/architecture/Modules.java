package dev.asf.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/**
 * The modules that Maven builds, found through the POMs, each with the role that its name gives it. Their classes are
 * read from {@code target/classes}: a class path scan would miss the runtimes, whose jars hide them.
 */
final class Modules {

    enum Role {
        // A suffix that ends another one comes after it.
        CORE("-core"),
        REST_API("-rest-api"),
        ADAPTER_API("-adapter-api"),
        MCP_SERVER("-mcp-server"),
        DBOS("-dbos"),
        CLIENT("-client"),
        PERSISTENCE("-persistence"),
        OTHER("");

        private final String suffix;

        Role(String suffix) {
            this.suffix = suffix;
        }

        static Role of(String module) {
            for (var role : values()) {
                if (module.endsWith(role.suffix)) {
                    return role;
                }
            }
            throw new IllegalStateException("No role for " + module);
        }
    }

    record Module(String name, Role role, Path classes) {}

    private final List<Module> modules;

    private Modules(List<Module> modules) {
        this.modules = modules;
    }

    /** Every module under the POM in {@code root} that has main sources. Fails if one of them is not compiled. */
    static Modules under(Path root) {
        var modules = new ArrayList<Module>();
        read(root, modules);
        var uncompiled = modules.stream()
                .filter(module -> !Files.isDirectory(module.classes()))
                .map(Module::name)
                .toList();
        if (!uncompiled.isEmpty()) {
            throw new IllegalStateException("No compiled classes in " + String.join(", ", uncompiled)
                    + "; build with: ./mvnw test -pl asf-architecture-tests -am");
        }
        return new Modules(List.copyOf(modules));
    }

    List<Module> all() {
        return modules;
    }

    /** The classes of all modules that have one of the roles. */
    JavaClasses classesOf(Role... roles) {
        var wanted = List.of(roles);
        return new ClassFileImporter()
                .importPaths(modules.stream()
                        .filter(module -> wanted.contains(module.role()))
                        .map(Module::classes)
                        .toList());
    }

    private static void read(Path directory, List<Module> found) {
        var project = parse(directory.resolve("pom.xml"));
        var children = new ArrayList<String>();
        for (var list : elements(project, "modules")) {
            for (var module : elements(list, "module")) {
                children.add(module.getTextContent().strip());
            }
        }
        children.forEach(child -> read(directory.resolve(child), found));
        if (Files.isDirectory(directory.resolve("src/main/java"))) {
            var name = elements(project, "artifactId").getFirst().getTextContent().strip();
            found.add(new Module(name, Role.of(name), directory.resolve("target/classes")));
        }
    }

    private static Element parse(Path pom) {
        try {
            return DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(pom.toFile())
                    .getDocumentElement();
        } catch (IOException | SAXException | ParserConfigurationException e) {
            throw new IllegalStateException("Cannot read " + pom, e);
        }
    }

    private static List<Element> elements(Element parent, String name) {
        var found = new ArrayList<Element>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && element.getTagName().equals(name)) {
                found.add(element);
            }
        }
        return found;
    }
}
