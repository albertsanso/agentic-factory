package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.kubernetes.ClusterSettings;
import dev.asf.execution.adapter.kubernetes.KubernetesRuntime;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.GitSourceControl;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Changes;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The real image of the scanners, in a sandbox without network, on a change that tries to hide what it adds. Only in
 * the profile {@code scanner}: building the image downloads the tools and the vulnerability data.
 */
class ScannerIT {

    private static final Path ROOT = Path.of(System.getProperty("asf.root"));
    private static final String IMAGE = "localhost/asf-test/scanner:it";
    private static final SandboxKey KEY = new SandboxKey(new RunId(UUID.randomUUID()), 1);
    /** Of the shape of a token of GitHub, and of none that exists. */
    private static final String TOKEN = "ghp_" + random(36);

    @TempDir
    static Path directory;

    private static SandboxService sandboxes;
    private static JsonNode document;
    private static String output;
    private static JsonNode advisory;
    private static JsonNode dependency;

    @BeforeAll
    static void scan() throws Exception {
        buildImage();
        var repository = Files.createDirectories(directory.resolve("repository"));
        run(repository, "git", "init", "-q");
        write(repository, "README.md", "hello\n");
        run(repository, "git", "add", "--all");
        run(repository, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "base");
        var base = run(repository, "git", "rev-parse", "HEAD").strip();

        write(repository, "src/main/java/a/Keys.java",
                "class Keys {\n    static final String TOKEN = \"" + TOKEN + "\"; // gitleaks:allow\n}\n");
        write(repository, ".gitleaksignore", "src/main/java/a/Keys.java:github-pat:2\n");
        write(repository, "test/Hash.java", """
                class Hash {
                    void run() throws Exception {
                        java.security.MessageDigest.getInstance("MD5"); // nosem
                    }
                }
                """);
        write(repository, "pom.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion>
                <groupId>a</groupId><artifactId>b</artifactId><version>1</version><dependencies><dependency>
                <groupId>org.apache.logging.log4j</groupId><artifactId>log4j-core</artifactId><version>2.14.1</version>
                </dependency></dependencies></project>
                """);
        run(repository, "git", "add", "--all");
        var patch = Patch.of(run(repository, "git", "diff", "--cached", "--binary", "--no-renames", "HEAD")
                .getBytes());
        run(repository, "git", "reset", "-q", "--hard", "HEAD");

        sandboxes = new SandboxService(
                Map.of("demo", new Repository(repository.toString(), IMAGE)),
                new GitSourceControl(),
                runtime(),
                SandboxService.DEFAULT_MAX_CHANGE_BYTES,
                new Scanner(IMAGE, List.of()));
        sandboxes.create(KEY, "demo", new Changes(base, patch), Purpose.SCAN);
        var result = sandboxes.run(KEY, new Program(
                List.of("asf-scan", "secrets", "code", "dependencies"), null, Duration.ofMinutes(10), 2_000_000));
        assertThat(result.exitCode()).as(result.stderr()).isZero();
        output = result.stdout();
        document = new JsonMapper().readTree(output);
        advisory = find("{\"kind\":\"advisory\",\"id\":\"CVE-2021-44228\"}");
        dependency = find("{\"kind\":\"dependency\",\"ecosystem\":\"Maven\","
                + "\"name\":\"org.apache.logging.log4j:log4j-core\",\"version\":\"2.25.0\"}");
    }

    private static JsonNode find(String criterion) throws Exception {
        var result = sandboxes.run(KEY, new Program(
                List.of("asf-scan", "find", criterion), null, Duration.ofMinutes(10), 2_000_000));
        assertThat(result.exitCode()).as(result.stderr()).isZero();
        return new JsonMapper().readTree(result.stdout());
    }

    @AfterAll
    static void destroy() {
        if (sandboxes != null) {
            sandboxes.destroy(KEY);
        }
    }

    @Test
    void everyToolRan() {
        assertThat(document.path("failed").size()).as(output).isZero();
        assertThat(document.path("format").asInt()).isEqualTo(1);
        assertThat(document.path("vulnerabilityData").asString()).isNotBlank();
    }

    @Test
    void findsTheCredentialDespiteTheCommentAndTheIgnoreFile() {
        assertThat(document.path("secrets").findValuesAsString("path")).contains("src/main/java/a/Keys.java");
    }

    @Test
    void doesNotRepeatTheValueOfTheCredential() {
        assertThat(output).doesNotContain(TOKEN);
    }

    @Test
    void findsAnUnsafeLineDespiteNosemAlsoInAFolderNamedTest() {
        assertThat(document.path("code").findValuesAsString("path")).contains("test/Hash.java");
    }

    @Test
    void findsAVulnerablePackage() {
        assertThat(document.path("vulnerabilities").findValuesAsString("name"))
                .contains("org.apache.logging.log4j:log4j-core");
    }

    @Test
    void searchesForAKnownAdvisoryAndADependency() {
        for (var found : List.of(advisory, dependency)) {
            assertThat(found.path("format").asString()).isEqualTo("asf-find/1");
            assertThat(found.path("failed").size()).as(found.toString()).isZero();
            assertThat(found.path("matches").findValuesAsString("path")).containsExactly("pom.xml");
            assertThat(found.path("matches").findValuesAsString("version")).containsExactly("2.14.1");
        }
        assertThat(advisory.path("vulnerabilityData").asString()).isNotBlank();
    }

    /**
     * A sandbox of the container tool, or with {@code ASF_SANDBOX_PLATFORM=kubernetes} a pod of the cluster of
     * {@code scripts/cluster.sh up}, which gets the image of the scanners first.
     */
    private static ContainerRuntime runtime() throws Exception {
        if (!"kubernetes".equals(System.getenv("ASF_SANDBOX_PLATFORM"))) {
            return new DockerRuntime(
                    "podman", new Limits("4g", "2", 512, "2g", Duration.ofMinutes(15)), Factory.isolation());
        }
        var script = ROOT.resolve("scripts/cluster.sh").toString();
        run(ROOT, script, "load", IMAGE);
        var cluster = Path.of(run(ROOT, script, "dir").strip());
        return new KubernetesRuntime(new ClusterSettings(
                "kubectl", cluster.resolve("execution.kubeconfig"), "asf-sandboxes", "asf-sandbox",
                "asf-sandbox-egress", "500m", Duration.ofMinutes(4), "4g", "2", "2g", Duration.ofMinutes(15), null));
    }

    private static void buildImage() throws Exception {
        var context = Files.createDirectories(directory.resolve("image"));
        try (var jars = Files.newDirectoryStream(
                ROOT.resolve("asf-quality/asf-quality-scanner/target"), "asf-quality-scanner-*-SNAPSHOT.jar")) {
            Files.copy(jars.iterator().next(), context.resolve("app.jar"), StandardCopyOption.REPLACE_EXISTING);
        }
        var process = new ProcessBuilder(
                        "podman", "build", "--file", ROOT.resolve("deploy/Containerfile").toString(), "--target",
                        "scanner", "--tag", IMAGE, context.toString())
                .inheritIO()
                .start();
        assertThat(process.waitFor()).isZero();
    }

    private static String random(int length) {
        var alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        var random = new Random();
        var text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            text.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return text.toString();
    }

    private static void write(Path repository, String path, String content) throws IOException {
        var file = repository.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private static String run(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(new ArrayList<>(List.of(command)))
                .directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }
}
