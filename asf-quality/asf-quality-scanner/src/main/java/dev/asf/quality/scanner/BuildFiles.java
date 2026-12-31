package dev.asf.quality.scanner;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads where the dependencies of a build file come from. The files are those of the change and untrusted: XML is read
 * without a DTD or external entities.
 */
final class BuildFiles {

    private static final String CENTRAL = "repo.maven.apache.org";
    private static final Set<String> CENTRAL_NAMES = Set.of(CENTRAL, "repo1.maven.org");

    /** Files that declare dependencies of ecosystems whose sources cannot be read here. */
    private static final Set<String> UNREAD = Set.of(
            "build.gradle", "build.gradle.kts", "libs.versions.toml", "requirements.txt", "pyproject.toml", "Pipfile",
            "poetry.lock", "go.mod", "Cargo.toml", "Cargo.lock", "Gemfile", "Gemfile.lock", "composer.json",
            "yarn.lock", "pnpm-lock.yaml", "packages.config", "Package.swift", "pubspec.yaml", "mix.exs");

    private BuildFiles() {}

    static boolean isPom(String path) {
        return name(path).equals("pom.xml");
    }

    static boolean isLock(String path) {
        return name(path).equals("package-lock.json");
    }

    static boolean isUnread(String path) {
        return UNREAD.contains(name(path));
    }

    static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static List<Document.Dependency> pom(String path, byte[] content) {
        return pom(path, content, false);
    }

    /**
     * What the {@code pom.xml} only manages, in the {@code dependencyManagement} of itself and its profiles: a version
     * that a search has to see, and no dependency that a change would add to the software.
     */
    static List<Document.Dependency> managed(String path, byte[] content) {
        return pom(path, content, true);
    }

    private static List<Document.Dependency> pom(String path, byte[] content, boolean managed) {
        Element project;
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            project = builder.parse(new ByteArrayInputStream(content)).getDocumentElement();
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new ToolFailure("the reader of pom.xml cannot read " + path);
        }
        var properties = new LinkedHashMap<String, String>();
        var scopes = new ArrayList<Element>();
        scopes.add(project);
        children(project, "profiles").forEach(profiles -> scopes.addAll(children(profiles, "profile")));
        for (var scope : scopes) {
            children(scope, "properties").forEach(list -> {
                for (var node = list.getFirstChild(); node != null; node = node.getNextSibling()) {
                    if (node instanceof Element property) {
                        properties.put(property.getTagName(), property.getTextContent().strip());
                    }
                }
            });
        }
        // A declared repository may serve any of them: the first one that is not Maven Central names the source.
        var source = CENTRAL;
        for (var scope : scopes) {
            for (var list : children(scope, "repositories")) {
                for (var repository : children(list, "repository")) {
                    var host = host(resolve(text(repository, "url"), properties));
                    if (source.equals(CENTRAL) && !CENTRAL_NAMES.contains(host)) {
                        source = host;
                    }
                }
            }
        }
        var found = new ArrayList<Document.Dependency>();
        for (var scope : scopes) {
            var declaring = managed
                    ? children(scope, "dependencyManagement").stream()
                            .flatMap(management -> children(management, "dependencies").stream())
                            .toList()
                    : children(scope, "dependencies");
            for (var list : declaring) {
                for (var dependency : children(list, "dependency")) {
                    var name = resolve(text(dependency, "groupId"), properties) + ":"
                            + resolve(text(dependency, "artifactId"), properties);
                    var version = resolve(text(dependency, "version"), properties);
                    var from = text(dependency, "scope").equals("system") ? "file" : source;
                    found.add(new Document.Dependency(
                            path, "Maven", name, version.contains("${") ? "" : version, from, ""));
                }
            }
        }
        return found;
    }

    static List<Document.Dependency> lock(String path, byte[] content) {
        try {
            var root = new JsonMapper().readTree(content);
            var packages = root.path("packages");
            if (!packages.isObject()) {
                // Version 1 of the lock file, which says nothing about licences.
                throw new ToolFailure("the reader of package-lock.json needs lockfileVersion 2 or 3: " + path);
            }
            var found = new ArrayList<Document.Dependency>();
            for (var entry : packages.properties()) {
                var key = entry.getKey();
                var value = entry.getValue();
                var at = key.lastIndexOf("node_modules/");
                if (at < 0 || value.path("link").asBoolean(false)) {
                    // The project itself and its workspaces are not dependencies.
                    continue;
                }
                var licence = value.path("license");
                found.add(new Document.Dependency(
                        path,
                        "npm",
                        value.path("name").asString(key.substring(at + "node_modules/".length())),
                        value.path("version").asString(""),
                        source(value.path("resolved").asString("")),
                        licence.isString() ? licence.asString() : ""));
            }
            return found;
        } catch (JacksonException e) {
            throw new ToolFailure("the reader of package-lock.json cannot read " + path);
        }
    }

    private static String source(String resolved) {
        if (resolved.isEmpty()) {
            return "";
        }
        if (resolved.startsWith("git")) {
            return "git";
        }
        if (resolved.startsWith("file:") || !resolved.contains(":")) {
            return "file";
        }
        return host(resolved);
    }

    private static String host(String url) {
        try {
            var uri = new URI(url.strip());
            if (uri.getHost() != null) {
                return uri.getHost().toLowerCase(java.util.Locale.ROOT);
            }
            return "file".equals(uri.getScheme()) ? "file" : "";
        } catch (URISyntaxException e) {
            return "";
        }
    }

    private static String resolve(String value, Map<String, String> properties) {
        var resolved = value;
        // Properties may name others; a circle ends here.
        for (int i = 0; i < 5 && resolved.startsWith("${") && resolved.endsWith("}"); i++) {
            resolved = properties.getOrDefault(resolved.substring(2, resolved.length() - 1), resolved);
        }
        return resolved;
    }

    private static List<Element> children(Element parent, String tag) {
        var found = new ArrayList<Element>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element && element.getTagName().equals(tag)) {
                found.add(element);
            }
        }
        return found;
    }

    private static String text(Element parent, String tag) {
        var found = children(parent, tag);
        return found.isEmpty() ? "" : found.getFirst().getTextContent().strip();
    }
}
