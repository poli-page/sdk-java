package page.poli.sdk.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.module.ModuleDescriptor;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import page.poli.sdk.docs.DocsSnippets;
import page.poli.sdk.internal.Version;

/**
 * Main is installable from any commit: {@code ./mvnw install} gives the version the commit is on
 * the way to, never the last released one once something changed, and never a snapshot.
 */
class VersionTest {

  private static final Pattern UNRELEASED_ENTRY =
      Pattern.compile("(?ms)^## \\[Unreleased\\]$(?:(?!^## \\[).)*?^- ");

  @Test
  void theUserAgentVersionIsThePomVersion() {
    assertThat(Version.VALUE).isEqualTo(Releases.pomVersion());
  }

  @Test
  void aCommitInstallIsNotASnapshot() {
    assertThat(Releases.pomVersion()).doesNotEndWith("-SNAPSHOT");
  }

  @Test
  void unreleasedChangesCarryAVersionAfterTheLastRelease() {
    String changelog = DocsSnippets.read(Path.of("CHANGELOG.md"));
    int after = UNRELEASED_ENTRY.matcher(changelog).find() ? 1 : 0;

    assertThat(
            ModuleDescriptor.Version.parse(Releases.pomVersion())
                .compareTo(ModuleDescriptor.Version.parse(Releases.lastRelease())))
        .as("pom %s, last release %s", Releases.pomVersion(), Releases.lastRelease())
        .isGreaterThanOrEqualTo(after);
  }

  @Test
  void theDemoRunsTheSdkOfThisCommit() {
    assertThat(DocsSnippets.read(Path.of("examples", "demo", "pom.xml")))
        .contains("<sdk.version>" + Releases.pomVersion() + "</sdk.version>");
  }
}
