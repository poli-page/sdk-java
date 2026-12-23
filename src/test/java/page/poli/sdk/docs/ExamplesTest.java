package page.poli.sdk.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static page.poli.sdk.docs.DocsSnippets.DOCS_EXAMPLES;
import static page.poli.sdk.docs.DocsSnippets.EXAMPLES;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.contract.MockServer;

/**
 * Compiles every example of {@code examples/} and runs it, in its own JVM and directory, against a
 * {@link MockServer} that answers each route with the API contract's {@code *.ok} case. An example
 * targets the production API, so the builder of the compiled copy gets the mock's URL.
 *
 * <p>Needs {@code POLI_CONTRACT}, as {@code ContractTest} does.
 */
class ExamplesTest {

  private static final String API_KEY = "pp_sandbox_00000000000000000000000000000000";
  private static final String BASE_URL = "System.getenv(\"POLI_PAGE_BASE_URL\")";
  private static final Pattern MAIN_CLASS = Pattern.compile("(?m)^(?:public )?class (\\w+)");
  private static final Pattern DOCUMENT_ID = Pattern.compile("(?<=/documents/)[^/]+");
  private static final Path STUBS = DOCS_EXAMPLES.resolve("Stubs.java");

  static Stream<Path> examples() {
    return Stream.concat(
            DocsSnippets.files(EXAMPLES, ".java").stream(),
            DocsSnippets.files(DOCS_EXAMPLES, ".java").stream())
        .filter(file -> !file.equals(STUBS));
  }

  @ParameterizedTest
  @MethodSource("examples")
  void compilesAndRunsAgainstTheMock(Path example, @TempDir Path directory) throws Exception {
    String source = DocsSnippets.read(example);
    Matcher main = MAIN_CLASS.matcher(source);
    assertThat(main.find()).as("a top-level class in %s", example).isTrue();
    compile(directory, main.group(1), againstTheMock(source));

    // What some examples expect to find in their working directory.
    Files.createDirectory(directory.resolve("invoices"));
    Files.writeString(directory.resolve("invoice.pdf"), "%PDF-1.4");

    Map<String, JsonNode> replies = contractReplies();
    List<String> unknown = new CopyOnWriteArrayList<>();
    AtomicReference<MockServer> server = new AtomicReference<>();
    server.set(
        MockServer.start(
            (index, origin) -> {
              MockServer.Recorded request = server.get().requests().get(index);
              String route = route(request.method(), request.target());
              JsonNode reply = replies.get(route);
              if (reply == null) {
                unknown.add(route);
                return new MockServer.Answer(599, Map.of(), new byte[0]);
              }
              return answer(reply, origin);
            }));
    try (MockServer mock = server.get()) {
      run(directory, main.group(1), mock.origin());
      // An example that catches its errors would hide a route the mock does not know.
      assertThat(unknown).as("routes the contract has no reply for").isEmpty();
      assertThat(mock.problems()).isEmpty();
    }
  }

  /** The source, with every client it builds pointed at the mock. */
  private static String againstTheMock(String source) {
    return source
        .replace(
            "PoliPageClient.builder()",
            "PoliPageClient.builder().baseUrl(java.net.URI.create(" + BASE_URL + "))")
        .replace("\"https://api.poli.page\"", BASE_URL);
  }

  private static void compile(Path directory, String mainClass, String source)
      throws IOException, InterruptedException, URISyntaxException {
    Path file = Files.writeString(directory.resolve(mainClass + ".java"), source);
    Path stubs = Files.copy(STUBS, directory.resolve(STUBS.getFileName()));
    jdk(
        directory,
        Map.of(),
        "javac",
        "-encoding",
        "UTF-8",
        "-d",
        ".",
        "-classpath",
        classPath(),
        file.getFileName().toString(),
        stubs.getFileName().toString());
  }

  private static void run(Path directory, String mainClass, String origin)
      throws IOException, InterruptedException, URISyntaxException {
    jdk(
        directory,
        Map.of("POLI_PAGE_API_KEY", API_KEY, "POLI_PAGE_BASE_URL", origin),
        "java",
        "-cp",
        "." + File.pathSeparator + classPath(),
        mainClass);
  }

  /**
   * Runs a tool of the running JDK and expects it to succeed. A process, because the tests run in
   * the SDK's module, which does not read {@code java.compiler}.
   */
  private static void jdk(
      Path directory, Map<String, String> environment, String tool, String... arguments)
      throws IOException, InterruptedException {
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", tool).toString());
    command.addAll(List.of(arguments));
    Path log = directory.resolve(tool + ".log");
    ProcessBuilder builder =
        new ProcessBuilder(command)
            .directory(directory.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile());
    builder.environment().putAll(environment);
    Process process = builder.start();
    try {
      assertThat(process.waitFor(60, TimeUnit.SECONDS)).as("%s ends", tool).isTrue();
    } finally {
      process.destroyForcibly().waitFor();
    }
    // Decoded leniently: the output is in the platform's charset.
    String output = new String(Files.readAllBytes(log), Charset.defaultCharset());
    assertThat(process.exitValue()).as("%s: %s", tool, output).isZero();
  }

  /** The SDK and its runtime dependencies, wherever this test run loaded them from. */
  private static String classPath() throws URISyntaxException {
    List<String> entries = new ArrayList<>();
    for (Class<?> type :
        List.of(
            PoliPageClient.class,
            ObjectMapper.class,
            JsonFactory.class,
            JsonProperty.class,
            LoggerFactory.class,
            Nullable.class)) {
      entries.add(
          Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString());
    }
    return String.join(File.pathSeparator, entries);
  }

  /** A request without its document id, such as {@code GET /v1/documents/{id}/proof}. */
  private static String route(String method, String target) {
    return method + " " + DOCUMENT_ID.matcher(target).replaceFirst("{id}");
  }

  /** The response of every route the contract's {@code *.ok} cases call. */
  private static Map<String, JsonNode> contractReplies() throws IOException {
    String contract = System.getenv("POLI_CONTRACT");
    assertThat(contract).as("POLI_CONTRACT, the pinned contract.json").isNotBlank();
    Map<String, JsonNode> replies = new LinkedHashMap<>();
    for (JsonNode c : new ObjectMapper().readTree(Path.of(contract).toFile()).path("cases")) {
      if (!c.path("id").asText().endsWith(".ok")) {
        continue;
      }
      JsonNode requests = c.path("expect").path("requests");
      for (int i = 0; i < requests.size(); i++) {
        replies.put(
            route(requests.get(i).path("method").asText(), requests.get(i).path("path").asText()),
            c.path("responses").get(i));
      }
    }
    return replies;
  }

  private static MockServer.Answer answer(JsonNode reply, String origin) {
    Map<String, String> headers = new LinkedHashMap<>();
    reply.path("headers").properties().forEach(h -> headers.put(h.getKey(), h.getValue().asText()));
    byte[] body = new byte[0];
    if (reply.has("json")) {
      headers.putIfAbsent("Content-Type", "application/json");
      body = reply.get("json").toString().replace("{{mock}}", origin).getBytes(StandardCharsets.UTF_8);
    } else if (reply.has("text")) {
      body = reply.get("text").asText().getBytes(StandardCharsets.UTF_8);
    } else if (reply.has("base64")) {
      body = Base64.getDecoder().decode(reply.get("base64").asText());
    }
    return new MockServer.Answer(reply.path("status").asInt(), headers, body);
  }
}
