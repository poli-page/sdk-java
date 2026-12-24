package page.poli.sdk.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import page.poli.sdk.Processes;
import page.poli.sdk.Processes.Result;

/**
 * {@code scripts/check-contract-version.sh} against a contract repository and a Maven repository
 * made here. The released jar holds one stub class, compared with the SDK's own classes.
 */
@DisabledOnOs(OS.WINDOWS)
class ReleaseCheckScriptTest {

  private static final Path SCRIPT = Path.of("scripts", "check-contract-version.sh");
  private static final Path COMPARISON =
      Path.of("src", "test", "java", "page", "poli", "sdk", "release", "RemovedSymbols.java");

  /** What a released jar held, by name: its file and its source. */
  private static final Map<String, List<String>> RELEASED =
      Map.of(
          "kept",
          List.of(
              "page/poli/sdk/model/DocumentPreviewResult",
              "package page.poli.sdk.model;"
                  + "public record DocumentPreviewResult(String html, int pageCount) {}"),
          "class",
          List.of(
              "page/poli/sdk/model/Gone",
              "package page.poli.sdk.model; public final class Gone {}"),
          "method",
          List.of(
              "page/poli/sdk/model/DocumentPreviewResult",
              "package page.poli.sdk.model;"
                  + "public record DocumentPreviewResult(String html, int pageCount) {"
                  + "  public String gone() { return html; }}"),
          "constant",
          List.of(
              "page/poli/sdk/model/PageFormat",
              "package page.poli.sdk.model; public enum PageFormat { A4, B0 }"),
          "internal",
          List.of(
              "page/poli/sdk/internal/Gone",
              "package page.poli.sdk.internal; public final class Gone {}"),
          "package-private",
          List.of("page/poli/sdk/model/Gone", "package page.poli.sdk.model; final class Gone {}"));

  @TempDir Path dir;

  private Path repo;

  private String sdkClasspath = Processes.sdkClasspath();

  @BeforeEach
  void repo() throws Exception {
    repo = Files.createDirectory(dir.resolve("sdk"));
    for (Path file : List.of(SCRIPT, COMPARISON)) {
      Files.createDirectories(repo.resolve(file).getParent());
      Files.copy(file, repo.resolve(file));
    }
    Path contract = Files.createDirectory(dir.resolve("contract"));
    succeed(contract, "git", "init", "--quiet");
    succeed(
        contract,
        "git",
        "-c",
        "user.name=test",
        "-c",
        "user.email=test@example.com",
        "-c",
        "commit.gpgsign=false",
        "commit",
        "--quiet",
        "--allow-empty",
        "-m",
        "contract");
    for (String tag : List.of("v0.19.0", "v0.20.0", "v1.0.0", "v1.1.0")) {
      succeed(contract, "git", "-c", "tag.gpgsign=false", "tag", "--no-sign", tag);
    }
    String sha = succeed(contract, "git", "rev-parse", "HEAD").strip();
    Files.writeString(repo.resolve("api-contract.pin"), sha + " v0.19.0\n");
  }

  @ParameterizedTest(name = "{0} {1} -> {2}: {3}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          class           | 0.19.0 | 0.19.1 | page.poli.sdk.model.Gone
          method          | 0.19.0 | 0.19.1 | page.poli.sdk.model.DocumentPreviewResult#gone()
          constant        | 0.19.0 | 0.19.1 | page.poli.sdk.model.PageFormat#B0
          class           | 1.0.0  | 1.1.0  | page.poli.sdk.model.Gone
          class           | 0.19.0 | 0.19.1-RC1 | page.poli.sdk.model.Gone
          """)
  void refusesARemovedPublicSymbolWithoutAMajorBump(
      String released, String last, String version, String symbol) throws Exception {
    publish(released, last);

    Result result = check(version);

    assertThat(result.output().lines()).anyMatch(line -> line.startsWith(symbol));
    assertThat(result.output()).contains("removes public symbols of v" + last);
    assertThat(result.exit()).isEqualTo(1);
  }

  @ParameterizedTest(name = "{0} {1} -> {2}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          kept            | 0.19.0 | 0.19.1
          internal        | 0.19.0 | 0.19.1
          package-private | 0.19.0 | 0.19.1
          class           | 0.19.0 | 0.20.0
          class           | 0.19.0 | 1.0.0
          class           | 1.0.0  | 1.0.0
          """)
  void passesAReleaseThatRemovesNothingOrBumpsTheMajor(String released, String last, String version)
      throws Exception {
    publish(released, last);

    Result result = check(version);

    assertThat(result.exit()).as(result.output()).isZero();
  }

  // 0.19.1 follows 0.19.0, not the 1.0.0 that is out already.
  @Test
  void comparesWithTheLastReleaseBelowTheVersion() throws Exception {
    publish("class", "1.0.0");
    publish("kept", "0.19.0");
    metadata("0.19.0", "1.0.0");

    Result result = check("0.19.1");

    assertThat(result.exit()).as(result.output()).isZero();
    assertThat(result.output()).contains("v0.19.0");
  }

  @Test
  void failsWhenTheReleasesCannotBeListed() throws Exception {
    Result result = check("0.19.1");

    assertThat(result.output()).contains("cannot list the releases");
    assertThat(result.exit()).isEqualTo(1);
  }

  // The Release workflow gives no classpath. The Maven here has nothing to build: it copies the
  // SDK's classes to target/classes and writes the dependencies where build-classpath is told to.
  @Test
  void buildsTheSdkWithMavenWhenNoClasspathIsGiven() throws Exception {
    publish("kept", "0.19.0");
    String[] built = sdkClasspath.split(File.pathSeparator, 2);
    Path mvnw =
        Files.writeString(
            repo.resolve("mvnw"),
            """
            #!/bin/sh
            mkdir target && cp -R '%s' target/classes
            for arg; do
              case "$arg" in -Dmdep.outputFile=*) printf %%s '%s' > "${arg#*=}" ;; esac
            done
            """
                .formatted(built[0], built[1]));
    assertThat(mvnw.toFile().setExecutable(true)).isTrue();
    sdkClasspath = "";

    Result result = check("0.19.1");

    assertThat(result.exit()).as(result.output()).isZero();
    assertThat(result.output()).contains("Every public symbol of v0.19.0 is still there");
  }

  private void publish(String released, String version) throws Exception {
    List<String> stub = RELEASED.get(released);
    Path sources = dir.resolve("stubs").resolve(version);
    Path source = sources.resolve(stub.get(0) + ".java");
    Files.createDirectories(source.getParent());
    Files.writeString(source, stub.get(1));
    Path classes = sources.resolve("classes");
    succeed(dir, Processes.jdk("javac"), "-d", classes.toString(), source.toString());

    Path jar = maven().resolve(version).resolve("sdk-" + version + ".jar");
    Files.createDirectories(jar.getParent());
    try (OutputStream file = Files.newOutputStream(jar);
        JarOutputStream out = new JarOutputStream(file)) {
      out.putNextEntry(new JarEntry(stub.get(0) + ".class"));
      Files.copy(classes.resolve(stub.get(0) + ".class"), out);
    }
    metadata(version);
  }

  private void metadata(String... versions) throws IOException {
    String list =
        Stream.of(versions)
            .map(v -> "      <version>" + v + "</version>\n")
            .collect(Collectors.joining());
    Files.createDirectories(maven());
    Files.writeString(
        maven().resolve("maven-metadata.xml"),
        "<metadata>\n  <versioning>\n    <versions>\n"
            + list
            + "    </versions>\n  </versioning>\n</metadata>\n");
  }

  private Path maven() {
    return dir.resolve("maven/page/poli/sdk");
  }

  private Result check(String version) throws Exception {
    return run(repo, "bash", SCRIPT.toString(), version);
  }

  private String succeed(Path directory, String... command) throws Exception {
    Result result = run(directory, command);
    assertThat(result.exit()).as(result.output()).isZero();
    return result.output();
  }

  private Result run(Path directory, String... command) throws Exception {
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
    builder.environment().put("API_CONTRACT_REMOTE", dir.resolve("contract").toString());
    builder.environment().put("SDK_REPOSITORY", dir.resolve("maven").toUri().toString());
    // The SDK's classes and dependencies, in place of the Maven build the script runs.
    builder.environment().put("SDK_CLASSPATH", sdkClasspath);
    String java = Path.of(Processes.jdk("java")).getParent().toString();
    builder.environment().put("PATH", java + File.pathSeparator + System.getenv("PATH"));
    return Processes.run(builder);
  }
}
