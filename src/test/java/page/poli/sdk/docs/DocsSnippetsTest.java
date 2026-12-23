package page.poli.sdk.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static page.poli.sdk.docs.DocsSnippets.DOCS_EXAMPLES;
import static page.poli.sdk.docs.DocsSnippets.fences;
import static page.poli.sdk.docs.DocsSnippets.read;
import static page.poli.sdk.docs.DocsSnippets.snippet;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import page.poli.sdk.docs.DocsSnippets.Fence;

/**
 * The pages below hold no Java or Kotlin of their own. A docs page embeds a file of {@code
 * examples/}; the README, which GitHub renders as is and so cannot include a file, holds a copy
 * under a {@code <!-- snippet: <file> -->} marker. {@code page.poli.sdk.ExamplesTest} runs those
 * files.
 */
class DocsSnippetsTest {

  private static final Path README = Path.of("README.md");

  private static final List<Path> DOCS_PAGES =
      Stream.of(
              "concepts/authentication",
              "concepts/configuration",
              "concepts/output-handling",
              "concepts/render-modes",
              "getting-started/install",
              "getting-started/quick-start",
              "production/cancellation",
              "production/errors",
              "production/observability",
              "production/retries-and-idempotency")
          .map(slug -> Path.of("docs/src/content/docs", slug + ".mdx"))
          .toList();

  /** Every line a shell, JSON or YAML fence may hold; comments are free. */
  private static final Map<String, Set<String>> ALLOWED_LINES =
      Map.of(
          "bash",
          Set.of(
              "./scripts/demo", "export POLI_PAGE_API_KEY=pp_sandbox_x   # replace with your key"),
          "json",
          Set.of(),
          "yaml",
          Set.of());

  /** Fences with no code of the SDK: dependency declarations and plain text. */
  private static final Set<String> FREE_LANGUAGES = Set.of("xml", "groovy", "text");

  /** The only pages that may hold those: the others have no dependency or plain text to show. */
  private static final Set<Path> PAGES_WITH_FREE_FENCES =
      Set.of(
          README,
          Path.of("docs/src/content/docs/concepts/authentication.mdx"),
          Path.of("docs/src/content/docs/getting-started/install.mdx"));

  private static final Set<String> SDK_LANGUAGES = Set.of("java", "kotlin");

  private static final Pattern IMPORT =
      Pattern.compile("(?m)^import (\\w+) from '@(examples/\\S+)\\?raw';$");

  /** A version of the SDK, in a Maven or a Gradle dependency. */
  private static final Pattern SDK_VERSION =
      Pattern.compile(
          "(?:page\\.poli:sdk:|<artifactId>sdk</artifactId>\\s*<version>)(\\d[\\w.-]*)");

  static Stream<Path> installSnippets() {
    return Stream.of(
        README,
        Path.of("docs/src/content/docs/getting-started/install.mdx"),
        DOCS_EXAMPLES.resolve("install.gradle.kts"),
        DOCS_EXAMPLES.resolve("readme-install.gradle.kts"));
  }

  static Stream<Path> pages() {
    return Stream.concat(Stream.of(README), DOCS_PAGES.stream());
  }

  static Stream<Path> docsPages() {
    return DOCS_PAGES.stream();
  }

  @ParameterizedTest
  @MethodSource("pages")
  void otherFencesAreFreeOrAllowListed(Path page) {
    for (Fence fence : fences(read(page))) {
      if (SDK_LANGUAGES.contains(fence.lang())
          || (FREE_LANGUAGES.contains(fence.lang()) && PAGES_WITH_FREE_FENCES.contains(page))) {
        continue;
      }
      assertThat(ALLOWED_LINES).as("language of a fence").containsKey(fence.lang());
      assertThat(
              fence
                  .body()
                  .lines()
                  .map(String::strip)
                  .filter(line -> !line.isEmpty() && !line.startsWith("#")))
          .allSatisfy(line -> assertThat(ALLOWED_LINES.get(fence.lang())).contains(line));
    }
  }

  @Test
  void everyReadmeSnippetIsACopyOfItsExample() {
    List<Fence> code =
        fences(read(README)).stream()
            .filter(fence -> SDK_LANGUAGES.contains(fence.lang()))
            .toList();

    assertThat(code).isNotEmpty();
    for (Fence fence : code) {
      assertThat(fence.file()).as("snippet marker above:\n%s", fence.body()).isNotNull();
      assertThat(fence.body())
          .as("README copy of %s", fence.file())
          .isEqualTo(snippet(read(Path.of(fence.file()))));
    }
  }

  @ParameterizedTest
  @MethodSource("installSnippets")
  void installSnippetsShowTheVersionOfThePom(Path file) {
    String released = sdkVersions(Path.of("pom.xml")).get(0);
    assumeFalse(released.contains("-"), "the install snippets keep the last stable version");

    assertThat(sdkVersions(file)).isNotEmpty().containsOnly(released);
  }

  private static List<String> sdkVersions(Path file) {
    return SDK_VERSION.matcher(read(file)).results().map(found -> found.group(1)).toList();
  }

  @ParameterizedTest
  @MethodSource("docsPages")
  void docsPagesEmbedExampleFiles(Path page) {
    String source = read(page);

    assertThat(fences(source)).extracting(Fence::lang).doesNotContainAnyElementsOf(SDK_LANGUAGES);
    var imports = IMPORT.matcher(source).results().toList();
    assertThat(imports).isNotEmpty();
    for (var embedded : imports) {
      assertThat(Path.of(embedded.group(2))).isRegularFile();
      // Snippet cuts to the snippet markers; Code shows a file that has none.
      assertThat(source)
          .containsPattern("<(Snippet source|Code code)=\\{" + embedded.group(1) + "\\} ");
    }
  }

  @Test
  void everyDocsExampleIsShownByAPage() {
    List<String> shown = pages().map(DocsSnippets::read).toList();

    assertThat(DocsSnippets.files(DOCS_EXAMPLES, ""))
        .filteredOn(file -> !file.endsWith("Stubs.java"))
        .isNotEmpty()
        .allSatisfy(
            file -> {
              String path = file.toString().replace('\\', '/');
              assertThat(shown)
                  .as("a page shows %s", path)
                  .anyMatch(
                      page ->
                          page.contains("<!-- snippet: " + path + " -->")
                              || page.contains("'@" + path + "?raw'"));
            });
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "```java\nint a;\n```\n",
        "``` java title=\"A.java\"\nint a;\n```\n",
        "```java {1}\nint a;\n```  \n",
        "  ```java\nint a;\n  ```\n",
        "~~~java\nint a;\n~~~\n",
        "````java\nint a;\n````\n"
      })
  void seesAFenceInEveryForm(String markdown) {
    assertThat(fences(markdown)).containsExactly(new Fence("java", "int a;\n", null));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          a\\nb\\n                                                 | a\\nb\\n
          x\\n  // snippet:start\\n  a\\n\\n    b\\n  // snippet:end\\n | a\\n\\n  b\\n
          """)
  void cutsTheSnippetOfAnExample(String source, String expected) {
    assertThat(snippet(source.translateEscapes())).isEqualTo(expected.translateEscapes());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "// snippet:start\na\n",
        "a\n// snippet:end\n",
        "// snippet:end\n// snippet:start\n"
      })
  void refusesASnippetMarkerWithoutItsPair(String source) {
    assertThatThrownBy(() -> snippet(source)).isInstanceOf(IllegalArgumentException.class);
  }
}
