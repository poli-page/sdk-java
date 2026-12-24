package page.poli.sdk.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The scripts published beside the contract in <a
 * href="https://github.com/poli-page/api-contract">poli-page/api-contract</a>, fetched from the
 * commit {@code api-contract.pin} names, and the processes the tests run them in.
 */
final class ContractRepo {

  private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

  static final Path ROOT = Path.of("").toAbsolutePath();

  /** Another Python interpreter than the default is named by {@code POLI_PYTHON}. */
  static final String PYTHON =
      System.getenv().getOrDefault("POLI_PYTHON", WINDOWS ? "python" : "python3");

  record Result(int exit, String output) {}

  private ContractRepo() {}

  /** The Python of a virtual environment at {@code venv}. */
  static Path venvPython(Path venv) {
    return venv.resolve(WINDOWS ? "Scripts/python.exe" : "bin/python");
  }

  /** Downloads {@code files} of the pinned commit; returns the directory that holds them. */
  static Path fetch(String... files) throws Exception {
    String sha = Files.readAllLines(ROOT.resolve("api-contract.pin")).get(0).split(" ")[0];
    Path directory = ROOT.resolve("target/census").resolve(sha);
    HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build();
    for (String file : files) {
      Path target = directory.resolve(file);
      // A commit never changes, so a file already downloaded from it is the right one.
      if (Files.exists(target)) {
        continue;
      }
      URI uri =
          URI.create(
              "https://raw.githubusercontent.com/poli-page/api-contract/" + sha + "/" + file);
      Files.createDirectories(target.getParent());
      // Moved into place once whole: an interrupted write is never reused.
      Path part = Files.createTempFile(target.getParent(), "download", ".part");
      Files.write(part, download(http, uri));
      Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
    }
    return directory;
  }

  // Like the workflows' `curl --retry 3`: a network error, a 429 or a 5xx is tried again.
  private static byte[] download(HttpClient http, URI uri) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).build();
    for (int retry = 0; ; retry++) {
      try {
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        int status = response.statusCode();
        if (retry == 3 || (status != 429 && status < 500)) {
          assertThat(status).as("GET %s", uri).isEqualTo(200);
          return response.body();
        }
      } catch (IOException e) {
        if (retry == 3) {
          throw e;
        }
      }
      Thread.sleep(Duration.ofSeconds(1L << retry).toMillis());
    }
  }

  /** Runs a command that has to succeed; returns what it printed. */
  static String succeed(Path directory, String... command) throws Exception {
    Result result = run(directory, Map.of(), command);
    assertThat(result.exit()).as(result.output()).isZero();
    return result.output();
  }

  static Result run(Path directory, Map<String, String> environment, String... command)
      throws IOException, InterruptedException {
    Path log = Files.createTempFile("contract", ".log");
    try {
      ProcessBuilder builder =
          new ProcessBuilder(command)
              .directory(directory.toFile())
              .redirectErrorStream(true)
              .redirectOutput(log.toFile());
      builder.environment().putAll(environment);
      Process process = builder.start();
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
