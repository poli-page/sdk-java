package page.poli.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import page.poli.sdk.contract.MockServer;

/**
 * The Java code of the docs lives in files under {@code examples/}. Each one is compiled and run,
 * in its own JVM, against a local {@link MockServer}. Where an example handles a failure, it also
 * runs against that failure; {@code docs/cancellation-timeout.java} and {@code
 * docs/readme-cancellation-async.java} handle none, so only their success path runs. {@code
 * page.poli.sdk.docs.DocsSnippetsTest} checks what the pages show of those files.
 */
class ExamplesTest {

  private static final Path EXAMPLES = Path.of("examples");

  /** Stand-ins for third-party libraries, appended to every example. No program of its own. */
  private static final Path STUBS = EXAMPLES.resolve("docs/Stubs.java");

  private static final String BUILDER = "PoliPageClient.builder()";

  private static final String PDF = "%PDF-1.7 example";

  private static final String DESCRIPTOR =
      "{\"documentId\":\"doc_abc123\",\"pageCount\":1,\"sizeBytes\":16,"
          + "\"createdAt\":\"2026-01-01T00:00:00Z\",\"presignedPdfUrl\":\"%s/pdf\"}";

  /** One request an example is expected to send, and what the mock answers. */
  private enum Exchange {
    RENDER("POST /v1/render", 200, DESCRIPTOR),
    PDF_DOWNLOAD("GET /pdf", 200, PDF),
    RENDER_PREVIEW("POST /v1/preview", 200, "<p>preview</p>"),
    ME(
        "GET /v1/me",
        200,
        "{\"auth\":{\"mode\":\"api-key\"},"
            + "\"key\":{\"id\":\"key_1\",\"name\":\"ci\",\"prefix\":\"pp_sandbox\","
            + "\"preview\":\"pp_sandbox_0000\",\"createdAt\":\"2026-01-01T00:00:00Z\"},"
            + "\"org\":{\"id\":\"org_1\",\"slug\":\"acme\",\"name\":\"Acme\","
            + "\"tier\":\"free\",\"lifecycleStatus\":\"active\"}}"),
    GET("GET /v1/documents/doc_abc123", 200, DESCRIPTOR),
    GET_DELETED("GET /v1/documents/doc_abc123", 410, "{\"error\":\"DOCUMENT_GONE\"}"),
    DELETE("DELETE /v1/documents/doc_abc123", 204, ""),
    PREVIEW("GET /v1/documents/doc_abc123/preview", 200, "<p>preview</p>"),
    THUMBNAILS(
        "POST /v1/documents/doc_abc123/thumbnails",
        200,
        "{\"thumbnails\":[{\"page\":1,\"width\":480,\"height\":679,"
            + "\"contentType\":\"image/png\",\"data\":\"AAAA\"}]}"),
    PROOF(
        "GET /v1/documents/doc_abc123/proof",
        200,
        "{\"proof\":{\"document\":{\"state\":\"available\"},"
            + "\"hashes\":{\"pdfSha256\":\"ab\"}},\"jws\":\"a.b.c\"}"),
    VERIFY("POST /v1/integrity/verify", 200, "{\"matches\":[]}"),
    RENDER_UNAUTHORIZED("POST /v1/render", 401, "{\"error\":\"INVALID_API_KEY\"}"),
    // No Retry-After header.
    RENDER_QUOTA("POST /v1/render", 429, "{\"error\":\"QUOTA_EXCEEDED\"}"),
    // No answer, so the example's own timer cancels the call.
    RENDER_HANGS("POST /v1/render", 0, "");

    private final String request;
    private final int status;
    private final String body;

    Exchange(String request, int status, String body) {
      this.request = request;
      this.status = status;
      this.body = body;
    }

    MockServer.Reply reply(String origin) {
      if (status == 0) {
        return new MockServer.Hang();
      }
      return new MockServer.Answer(
          status,
          Map.of("Content-Type", "application/json", "X-Document-Page-Count", "1"),
          body.replace("%s", origin).getBytes(StandardCharsets.UTF_8),
          -1,
          0);
    }
  }

  private static Stream<Arguments> examples() {
    List<Exchange> renderPdf = List.of(Exchange.RENDER, Exchange.PDF_DOWNLOAD);
    return Stream.of(
        arguments("poli-page-client.java", List.of()),
        arguments("render-pdf.java", renderPdf),
        arguments("render-pdf-stream.java", renderPdf),
        arguments("render-to-file.java", renderPdf),
        arguments("render-document.java", List.of(Exchange.RENDER)),
        arguments("render-preview.java", List.of(Exchange.RENDER_PREVIEW)),
        arguments("auth-whoami.java", List.of(Exchange.ME)),
        arguments("documents-get.java", List.of(Exchange.GET)),
        arguments("documents-delete.java", List.of(Exchange.DELETE, Exchange.GET_DELETED)),
        arguments("documents-preview.java", List.of(Exchange.PREVIEW)),
        arguments("documents-thumbnails.java", List.of(Exchange.THUMBNAILS)),
        arguments("documents-proof.java", List.of(Exchange.PROOF)),
        arguments("documents-verify.java", List.of(Exchange.VERIFY)),
        arguments("docs/quick-start-render.java", renderPdf),
        arguments("docs/quick-start-save.java", renderPdf),
        arguments("docs/cancellation-blocking.java", renderPdf),
        arguments("docs/cancellation-async.java", renderPdf),
        arguments("docs/cancellation-timeout.java", renderPdf),
        arguments("docs/errors-hierarchy.java", renderPdf),
        arguments("docs/errors-quota.java", renderPdf),
        arguments("docs/observability-hooks.java", renderPdf),
        arguments("docs/retries-disabled.java", List.of()),
        arguments("docs/retries-observe.java", List.of()),
        arguments("docs/retries-policy.java", renderPdf),
        arguments("docs/authentication-client.java", List.of()),
        arguments("docs/client-setup.java", List.of()),
        arguments("docs/client-timeout.java", List.of()),
        arguments("docs/concurrency.java", List.of(Exchange.RENDER, Exchange.RENDER)),
        arguments("docs/configuration.java", List.of()),
        arguments(
            "docs/document-integrity.java", List.of(Exchange.GET, Exchange.PROOF, Exchange.VERIFY)),
        arguments("docs/error-handling.java", renderPdf),
        arguments("docs/idempotency-key.java", renderPdf),
        arguments("docs/observability.java", List.of()),
        arguments("docs/output-delete-after.java", List.of(Exchange.RENDER)),
        arguments("docs/output-document.java", List.of(Exchange.RENDER)),
        arguments("docs/output-pdf.java", renderPdf),
        arguments("docs/output-stream.java", renderPdf),
        arguments("docs/output-to-file.java", renderPdf),
        arguments("docs/quick-start.java", renderPdf),
        arguments("docs/readme-cancellation-async.java", renderPdf),
        arguments("docs/readme-configuration.java", List.of()),
        arguments("docs/render-async.java", renderPdf),
        arguments("docs/render-input-options.java", renderPdf),
        arguments("docs/render-input.java", renderPdf),
        arguments("docs/render-own-template.java", renderPdf),
        arguments(
            "docs/stored-documents.java",
            List.of(
                Exchange.RENDER,
                Exchange.GET,
                Exchange.PDF_DOWNLOAD,
                Exchange.THUMBNAILS,
                Exchange.DELETE)));
  }

  /** An example, the failure it meets and what it prints when it handles it. */
  private static Stream<Arguments> failures() {
    return Stream.of(
        arguments("docs/errors-hierarchy.java", Exchange.RENDER_UNAUTHORIZED, "API key rejected"),
        arguments(
            "docs/errors-hierarchy.java", Exchange.RENDER_QUOTA, "rate limited, retry after PT1M"),
        arguments("docs/errors-quota.java", Exchange.RENDER_QUOTA, ""),
        arguments("docs/error-handling.java", Exchange.RENDER_UNAUTHORIZED, ""),
        arguments("docs/error-handling.java", Exchange.RENDER_QUOTA, ""),
        arguments("docs/cancellation-blocking.java", Exchange.RENDER_HANGS, "cancelled"),
        arguments("docs/cancellation-async.java", Exchange.RENDER_HANGS, ""));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("examples")
  void exampleCompilesAndRuns(String file, List<Exchange> exchanges, @TempDir Path dir)
      throws Exception {
    runAgainstMock(file, exchanges, dir);
  }

  @ParameterizedTest(name = "{0} {1}")
  @MethodSource("failures")
  void exampleHandlesItsFailure(String file, Exchange failure, String printed, @TempDir Path dir)
      throws Exception {
    assertThat(runAgainstMock(file, List.of(failure), dir)).contains(printed);
  }

  /** Run an example that must send exactly these requests and end well; returns what it printed. */
  private static String runAgainstMock(String file, List<Exchange> exchanges, Path dir)
      throws Exception {
    String source = Files.readString(EXAMPLES.resolve(file));
    // Without this an example would call the real API.
    assertThat(source).contains(BUILDER);
    // documents-verify.java hashes this file.
    Files.writeString(dir.resolve("invoice.pdf"), PDF);
    try (MockServer server =
        MockServer.start((index, origin) -> exchanges.get(index).reply(origin))) {
      Path program = dir.resolve("Example.java");
      Files.writeString(
          program,
          source
                  .replace(
                      BUILDER,
                      BUILDER + ".baseUrl(java.net.URI.create(\"" + server.origin() + "\"))")
                  .replace("https://api.poli.page", server.origin())
              + Files.readString(STUBS));

      String output = run(program, dir);

      assertThat(server.requests())
          .extracting(r -> r.method() + " " + r.target())
          .containsExactlyElementsOf(exchanges.stream().map(e -> e.request).toList());
      return output;
    }
  }

  @Test
  void everyExampleFileIsRun() throws IOException {
    Set<String> onDisk = new TreeSet<>();
    for (Path folder : List.of(EXAMPLES, EXAMPLES.resolve("docs"))) {
      try (Stream<Path> files = Files.list(folder)) {
        files
            .filter(f -> f.toString().endsWith(".java") && !f.equals(STUBS))
            .forEach(f -> onDisk.add(EXAMPLES.relativize(f).toString().replace('\\', '/')));
      }
    }
    assertThat(examples().map(a -> (String) a.get()[0]))
        .containsExactlyInAnyOrderElementsOf(onDisk);
  }

  /** Compile and run a single-file program, as {@code java Example.java} does. */
  private static String run(Path program, Path dir) throws Exception {
    Path output = dir.resolve("output.txt");
    ProcessBuilder builder =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp",
                sdkClasspath(),
                program.toString())
            .directory(dir.toFile())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile());
    builder.environment().put("POLI_PAGE_API_KEY", "pp_sandbox_00000000000000000000000000000000");
    Process process = builder.start();
    boolean ended = process.waitFor(60, TimeUnit.SECONDS);
    if (!ended) {
      process.destroyForcibly();
    }
    assertThat(ended).as("the example ends: %s", Files.readString(output)).isTrue();
    assertThat(process.exitValue()).as(Files.readString(output)).isZero();
    return Files.readString(output);
  }

  /** What a user's project has on its classpath: the SDK and its dependencies. */
  private static String sdkClasspath() {
    return Stream.of(
            PoliPageClient.class,
            ObjectMapper.class,
            JsonFactory.class,
            JsonProperty.class,
            LoggerFactory.class,
            Nullable.class)
        .map(ExamplesTest::location)
        .collect(Collectors.joining(File.pathSeparator));
  }

  private static String location(Class<?> type) {
    try {
      return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }
}
