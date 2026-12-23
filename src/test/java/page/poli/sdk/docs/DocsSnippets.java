package page.poli.sdk.docs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** What the two snippet tests share: reading the repo, its fences and its snippet regions. */
final class DocsSnippets {

  static final Path EXAMPLES = Path.of("examples");
  static final Path DOCS_EXAMPLES = EXAMPLES.resolve("docs");

  private static final String START = "// snippet:start";
  private static final String END = "// snippet:end";

  private static final Pattern FENCE =
      Pattern.compile(
          "(?m)^(?:<!-- snippet: (?<file>\\S+) -->\\n)?"
              + "(?<indent>[ \\t]*)(?<ticks>`{3,}|~{3,})[ \\t]*(?<lang>[\\w+-]*)[^\\n]*\\n"
              + "(?<body>(?s:.*?))^[ \\t]*\\k<ticks>[ \\t]*$");

  /** A fenced code block, with the file of the {@code <!-- snippet: -->} marker above it. */
  record Fence(String lang, String body, @Nullable String file) {}

  private DocsSnippets() {}

  /** A file of the repo, with Unix line ends whatever the checkout wrote. */
  static String read(Path path) {
    try {
      return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static List<Path> files(Path directory, String suffix) {
    try (Stream<Path> files = Files.list(directory)) {
      return files.filter(file -> file.toString().endsWith(suffix)).sorted().toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static List<Fence> fences(String markdown) {
    List<Fence> fences = new ArrayList<>();
    Matcher m = FENCE.matcher(markdown);
    while (m.find()) {
      fences.add(new Fence(m.group("lang"), m.group("body"), m.group("file")));
    }
    return fences;
  }

  /**
   * What a page shows of an example file: the lines between the snippet markers, dedented to the
   * start marker, or the whole file when it has none. {@code docs/src/components/Snippet.astro}
   * applies the same rule.
   */
  static String snippet(String source) {
    List<String> lines = source.lines().toList();
    int start = indexOfMarker(lines, START);
    int end = indexOfMarker(lines, END);
    if (start < 0 && end < 0) {
      return source;
    }
    if (start < 0 || end < start) {
      throw new IllegalArgumentException("a snippet marker without its pair");
    }
    int indent = lines.get(start).indexOf(START);
    StringBuilder snippet = new StringBuilder();
    for (String line : lines.subList(start + 1, end)) {
      snippet.append(line.substring(Math.min(indent, line.length()))).append('\n');
    }
    return snippet.toString();
  }

  private static int indexOfMarker(List<String> lines, String marker) {
    for (int i = 0; i < lines.size(); i++) {
      if (lines.get(i).strip().equals(marker)) {
        return i;
      }
    }
    return -1;
  }
}
