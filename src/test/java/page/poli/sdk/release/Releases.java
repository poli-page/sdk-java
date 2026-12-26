package page.poli.sdk.release;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import page.poli.sdk.docs.DocsSnippets;

/** The versions the repo's own files give: the pom's and the changelog's. */
public final class Releases {

  private static final Pattern POM_VERSION =
      Pattern.compile("<artifactId>sdk</artifactId>\\s*<version>([^<]+)</version>");

  /** A stable release: {@code ## [1.2.3] - 2026-01-31}. A prerelease is not one. */
  private static final Pattern RELEASE_HEADING =
      Pattern.compile("(?m)^## \\[(\\d+\\.\\d+\\.\\d+)\\] - ");

  private Releases() {}

  /** The version a build of this commit installs. */
  public static String pomVersion() {
    return first(POM_VERSION, Path.of("pom.xml"));
  }

  /** The last stable version the changelog says was released. */
  public static String lastRelease() {
    return first(RELEASE_HEADING, Path.of("CHANGELOG.md"));
  }

  private static String first(Pattern pattern, Path file) {
    Matcher found = pattern.matcher(DocsSnippets.read(file));
    if (!found.find()) {
      throw new IllegalStateException("no version in " + file);
    }
    return found.group(1);
  }
}
