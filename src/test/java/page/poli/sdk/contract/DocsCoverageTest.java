package page.poli.sdk.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import page.poli.sdk.Processes.Result;

/**
 * Docs coverage: {@code scripts/extract-api/} generates the reference pages from the census ({@code
 * contract.json}), then the contract repository's {@code check-consumer.py docs} checks them.
 *
 * <p>It needs Node 22.18 or later, Python 3.9 or later, git, network access and {@code
 * POLI_CONTRACT}. {@code check-consumer.py} reads the last release from the git history: on a
 * shallow clone, CI's checkout, the test fetches it first when {@code CI} is set.
 */
class DocsCoverageTest {

  private static final Path ROOT = ContractRepo.ROOT;

  private static final Path REFERENCE = ROOT.resolve("docs/src/content/docs/reference");

  private static final ObjectMapper JSON = new ObjectMapper();

  private static Path contract;
  private static Path checker;

  @BeforeAll
  static void generate() throws Exception {
    String path = System.getenv("POLI_CONTRACT");
    assertThat(path).as("POLI_CONTRACT must name contract.json").isNotBlank();
    contract = Path.of(path).toAbsolutePath();
    Result node =
        ContractRepo.run(
            ROOT, Map.of(), "node", "-p", "process.version + ' ' + process.features.typescript");
    assertThat(node.output().strip())
        .as("the extractor needs a Node that runs TypeScript as is: 22.18 or later")
        .endsWith(" strip");
    checker = ContractRepo.fetch("check-consumer.py").resolve("check-consumer.py");

    Result extracted = extract(contract);
    assertThat(extracted.exit()).as(extracted.output()).isZero();
  }

  @Test
  void the_reference_covers_the_contract() throws Exception {
    if (System.getenv("CI") != null) {
      fetchHistory(ROOT);
    }

    Result result =
        ContractRepo.run(
            ROOT,
            Map.of("POLI_CONTRACT", contract.toString()),
            ContractRepo.PYTHON,
            checker.toString(),
            "docs");

    assertThat(result.exit()).as(result.output()).isZero();
  }

  @ParameterizedTest(name = "{0}: {1}")
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '^',
      textBlock =
          """
          methods/render-pdf.mdx | byte[] pdf(RenderInput input)
          methods/render-pdf.mdx | "name":"project","type":"String","required":true,"description":"the project slug
          methods/render-pdf.mdx | "name":"idempotencyKey","type":"String","required":false
          methods/documents-thumbnails.mdx | List<Thumbnail> thumbnails(String id, ThumbnailOptions options)
          methods/documents-thumbnails.mdx | "name":"options","type":"ThumbnailOptions","required":false,"description":"optional width, format (jpeg, webp, png), quality (jpeg only)
          methods/documents-verify.mdx | "name":"sha256","type":"String","required":true,"description":"the hash to look up: 64 lowercase hex characters
          methods/render-preview.mdx | DocumentPreviewResult preview(RenderInput input)
          methods/auth-whoami.mdx | Identity whoami()
          methods/render-to-file.mdx | "name":"path","type":"Path","required":true,"description":"destination file path — non-null; an existing file is overwritten"
          errors.mdx | Failed to download PDF: timeout
          errors.mdx | a key without the pp_ prefix
          errors.mdx | "code":"STORAGE_ERROR","when":"HTTP 500. The lookup of the organization's storage bucket failed. Retried like any 5xx."
          errors.mdx | "code":"unknown_error"
          errors.mdx | JSON that does not fit the expected type gets this code too
          client.mdx | [`render()`](../methods/render-pdf/)
          client.mdx | [`authAsync()`](../methods/auth-whoami/)
          client.mdx | [`renderToFile`](../methods/render-to-file/)
          methods/render-preview.mdx | Fields of `RenderInput`, set through `RenderInput.builder()`.
          methods/render-preview.mdx | "code":"RATE_LIMIT_EXCEEDED"
          methods/documents-thumbnails.mdx | "code":"RATE_LIMIT_EXCEEDED"
          methods/render-preview.mdx | "code":"UNSUPPORTED_FEATURE"
          methods/documents-thumbnails.mdx | "code":"UNSUPPORTED_FEATURE"
          types.mdx | Result of render().preview and documents().preview.
          _meta.json | "slug": "auth-whoami"
          """)
  void a_page_takes_its_names_from_the_census_and_its_docs_from_the_sources(
      String page, String fragment) throws IOException {
    assertThat(Files.readString(REFERENCE.resolve(page))).contains(fragment);
  }

  private static Stream<Arguments> undocumentable() {
    return Stream.of(
        change(
            "a new method",
            contract ->
                methods(contract).addObject().put("method", "render.fake").putArray("params"),
            "extractor: no documentation entry for render.fake"),
        change(
            "a removed method",
            contract -> methods(contract).removeAll().addObject().put("method", "auth.whoami"),
            "is documented but not in the census"),
        change(
            "a new param",
            contract ->
                ((ArrayNode) methods(contract).get(0).get("params"))
                    .addObject()
                    .put("name", "fakeParam")
                    .put("required", false),
            "no Java argument or record field for the census param fakeParam"),
        change(
            "a new code",
            contract -> ((ObjectNode) contract.at("/policy/apiCodes")).put("FAKE_CODE", 400),
            "extractor: PoliPageErrorCode has no documented constant for FAKE_CODE"));
  }

  private static Arguments change(String name, Consumer<ObjectNode> change, String message) {
    return arguments(name, change, message);
  }

  private static ArrayNode methods(ObjectNode contract) {
    return (ArrayNode) contract.get("sdkMethods");
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("undocumentable")
  void the_extractor_refuses_a_census_name_it_cannot_document(
      String name, Consumer<ObjectNode> change, String message, @TempDir Path dir)
      throws Exception {
    ObjectNode changed = (ObjectNode) JSON.readTree(contract.toFile());
    change.accept(changed);
    Path file = dir.resolve("contract.json");
    JSON.writeValue(file.toFile(), changed);

    Result result = extract(file);

    assertThat(result.exit()).as(result.output()).isNotZero();
    assertThat(result.output()).contains(message);
  }

  @Test
  void the_extractor_refuses_a_param_without_javadoc(@TempDir Path dir) throws Exception {
    Path root = copyOfTheInputs(dir);
    Path input = root.resolve("src/main/java/page/poli/sdk/input/RenderInput.java");
    String source = Files.readString(input);
    Files.writeString(input, source.replace("@param template ", "@param templat "));

    Result result = extract(root, Map.of("POLI_CONTRACT", contract.toString()));

    assertThat(result.exit()).as(result.output()).isNotZero();
    assertThat(result.output())
        .contains("extractor: no Javadoc for the param template of render.pdf");
  }

  @ParameterizedTest(name = "answers {0}: exit {1} after {2} requests")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          503,429,0,200 | 0 | 4
          503,503,503,503 | 1 | 4
          404 | 1 | 1
          """)
  void the_contract_download_is_retried_like_the_workflows_curl(
      String answers, int exit, int requests, @TempDir Path dir) throws Exception {
    Path root = copyOfTheInputs(dir);
    // Replaces fetch and the waits between the tries; the answer 0 is a dropped connection.
    Path stub =
        Files.writeString(
            dir.resolve("stub.mjs"),
            """
            import { readFileSync } from 'node:fs';
            const answers = process.env.STUB_ANSWERS.split(',').map(Number);
            const wait = globalThis.setTimeout;
            globalThis.setTimeout = (done) => wait(done, 0);
            globalThis.fetch = async () => {
              const status = answers.shift();
              console.log('request answered', status);
              if (status === 0) throw new TypeError('fetch failed');
              return new Response(readFileSync(process.env.STUB_CONTRACT), { status });
            };
            """);

    Result result =
        extract(
            root,
            Map.of(
                "POLI_CONTRACT",
                "",
                "NODE_OPTIONS",
                "--import=" + stub.toUri(),
                "STUB_ANSWERS",
                answers,
                "STUB_CONTRACT",
                contract.toString()));

    assertThat(result.exit()).as(result.output()).isEqualTo(exit);
    assertThat(result.output().lines().filter(line -> line.startsWith("request answered")))
        .as(result.output())
        .hasSize(requests);
  }

  /** The extractor and all it reads, in a directory where a test can change them. */
  private static Path copyOfTheInputs(Path dir) throws IOException {
    Path root = dir.resolve("sdk");
    for (String input :
        List.of(
            "scripts/extract-api",
            "src/main/java",
            "examples",
            "surface.map",
            "api-contract.pin",
            "pom.xml")) {
      try (Stream<Path> files = Files.walk(ROOT.resolve(input))) {
        for (Path file : files.filter(Files::isRegularFile).toList()) {
          Path target = root.resolve(ROOT.relativize(file).toString());
          Files.createDirectories(target.getParent());
          Files.copy(file, target);
        }
      }
    }
    return root;
  }

  @Test
  void a_shallow_clone_gets_the_history_and_the_tags(@TempDir Path dir) throws Exception {
    Path origin = Files.createDirectory(dir.resolve("origin"));
    ContractRepo.succeed(origin, "git", "init", "--quiet");
    commit(origin, "first");
    ContractRepo.succeed(origin, "git", "-c", "tag.gpgSign=false", "tag", "v0.1.0");
    commit(origin, "second");
    ContractRepo.succeed(
        dir, "git", "clone", "--quiet", "--depth", "1", origin.toUri().toString(), "clone");
    Path clone = dir.resolve("clone");

    fetchHistory(clone);

    assertThat(ContractRepo.succeed(clone, "git", "rev-parse", "--is-shallow-repository"))
        .startsWith("false");
    assertThat(ContractRepo.succeed(clone, "git", "tag", "--merged", "HEAD")).startsWith("v0.1.0");
  }

  private static void commit(Path repository, String message) throws Exception {
    ContractRepo.succeed(
        repository,
        "git",
        "-c",
        "user.name=test",
        "-c",
        "user.email=test@example.invalid",
        "-c",
        "commit.gpgSign=false",
        "commit",
        "--quiet",
        "--allow-empty",
        "-m",
        message);
  }

  /** Completes a shallow clone with the history of its HEAD and the tags. */
  private static void fetchHistory(Path repository) throws Exception {
    String shallow =
        ContractRepo.succeed(repository, "git", "rev-parse", "--is-shallow-repository");
    if (!shallow.strip().equals("true")) {
      return;
    }
    String head = ContractRepo.succeed(repository, "git", "rev-parse", "HEAD").strip();
    // HEAD by name: a pull request's merge commit is on no branch. --force: a release's checkout
    // writes its own tag ref.
    ContractRepo.succeed(
        repository, "git", "fetch", "--quiet", "--force", "--unshallow", "--tags", "origin", head);
  }

  private static Result extract(Path contractFile) throws Exception {
    return extract(ROOT, Map.of("POLI_CONTRACT", contractFile.toString()));
  }

  private static Result extract(Path root, Map<String, String> environment) throws Exception {
    return ContractRepo.run(root, environment, "node", "scripts/extract-api/main.ts");
  }
}
