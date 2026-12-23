package page.poli.sdk.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The shared census of <a
 * href="https://github.com/poli-page/api-contract">poli-page/api-contract</a> compares the public
 * methods, params and error codes that {@code surface.map} points at with the contract, both ways.
 *
 * <p>The census is fetched from the commit {@code api-contract.pin} names and runs in a virtual
 * environment under {@code target/}. It needs Python 3.9 or later ({@code POLI_PYTHON} names
 * another interpreter than the default), network access and {@code POLI_CONTRACT}.
 */
class CensusTest {

  private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

  private static final Path ROOT = Path.of("").toAbsolutePath();

  private static Path census;
  private static Path python;

  private record Result(int exit, String output) {}

  @BeforeAll
  static void install() throws Exception {
    String sha = Files.readAllLines(ROOT.resolve("api-contract.pin")).get(0).split(" ")[0];
    census = ROOT.resolve("target/census").resolve(sha);
    fetch(sha, "census.py", "requirements.txt", "queries/java.scm");

    String system = System.getenv().getOrDefault("POLI_PYTHON", WINDOWS ? "python" : "python3");
    Path venv = census.resolve("venv");
    succeed(system, "-m", "venv", venv.toString());
    python = venv.resolve(WINDOWS ? "Scripts/python.exe" : "bin/python");
    succeed(
        python.toString(),
        "-m",
        "pip",
        "install",
        "--quiet",
        "--require-hashes",
        "-r",
        census.resolve("requirements.txt").toString());
  }

  @Test
  void the_sdk_has_no_missing_and_no_extra_method_param_or_code() throws Exception {
    Result result = census(ROOT);

    assertThat(result.exit()).as(result.output()).isZero();
  }

  @Test
  void a_public_method_the_contract_does_not_have_is_reported(@TempDir Path copy) throws Exception {
    JsonNode surface = new ObjectMapper().readTree(ROOT.resolve("surface.map").toFile());
    List<String> files = new ArrayList<>(List.of("surface.map"));
    surface.get("files").forEach(file -> files.add(file.asText()));
    surface.get("codes").forEach(file -> files.add(file.asText()));
    for (String file : files) {
      Files.createDirectories(copy.resolve(file).getParent());
      Files.copy(ROOT.resolve(file), copy.resolve(file));
    }
    Path render = copy.resolve("src/main/java/page/poli/sdk/Render.java");
    String source = Files.readString(render);
    int end = source.lastIndexOf('}');
    Files.writeString(render, source.substring(0, end) + "public void fakeMethod() {}\n}\n");

    Result result = census(copy);

    assertThat(result.output().lines()).contains("Render: extra method render.fakeMethod");
    assertThat(result.exit()).isEqualTo(1);
  }

  private static void fetch(String sha, String... files) throws Exception {
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    for (String file : files) {
      URI uri =
          URI.create(
              "https://raw.githubusercontent.com/poli-page/api-contract/"
                  + sha
                  + "/census/"
                  + file);
      HttpResponse<byte[]> response =
          http.send(
              HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).build(),
              HttpResponse.BodyHandlers.ofByteArray());
      assertThat(response.statusCode()).as("GET %s", uri).isEqualTo(200);
      Path target = census.resolve(file);
      Files.createDirectories(target.getParent());
      Files.write(target, response.body());
    }
  }

  private static Result census(Path directory) throws Exception {
    return run(directory, python.toString(), census.resolve("census.py").toString(), "surface.map");
  }

  private static void succeed(String... command) throws Exception {
    Result result = run(ROOT, command);
    assertThat(result.exit()).as(result.output()).isZero();
  }

  private static Result run(Path directory, String... command)
      throws IOException, InterruptedException {
    Path log = Files.createTempFile("census", ".log");
    try {
      Process process =
          new ProcessBuilder(command)
              .directory(directory.toFile())
              .redirectErrorStream(true)
              .redirectOutput(log.toFile())
              .start();
      if (!process.waitFor(5, TimeUnit.MINUTES)) {
        process.destroyForcibly();
      }
      return new Result(
          process.waitFor(), new String(Files.readAllBytes(log), StandardCharsets.UTF_8));
    } finally {
      Files.delete(log);
    }
  }
}
