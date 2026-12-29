package page.poli.sdk.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import page.poli.sdk.Processes.Result;

/**
 * The shared census of <a
 * href="https://github.com/poli-page/api-contract">poli-page/api-contract</a> compares the public
 * methods, params and error codes that {@code surface.map} points at with the contract, both ways.
 *
 * <p>The census is fetched from the commit {@code api-contract.pin} names and runs in a virtual
 * environment under {@code target/}. It needs Python 3.9 or later ({@code POLI_PYTHON} names
 * another interpreter than the default), network access and {@code POLI_CONTRACT}.
 *
 * <p>The census reads the render, documents and auth facades, and {@code PoliPageClient}: each of
 * its public members is a namespace of the contract, or has a reason in {@code surface.map}'s
 * {@code clientMembers}.
 */
class CensusTest {

  private static final Path ROOT = ContractRepo.ROOT;

  private static Path census;
  private static Path python;

  @BeforeAll
  static void install() throws Exception {
    Path pinned =
        ContractRepo.fetch(
            "census/census.py", "census/requirements.txt", "census/queries/java.scm");
    census = pinned.resolve("census");

    Path venv = pinned.resolve("venv");
    ContractRepo.succeed(ROOT, ContractRepo.PYTHON, "-m", "venv", venv.toString());
    python = ContractRepo.venvPython(venv);
    ContractRepo.succeed(
        ROOT,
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

  @ParameterizedTest
  @CsvSource({
    "Render.java, Render: extra method render.fakeMethod",
    "PoliPageClient.java, PoliPageClient: extra client member fakeMethod"
  })
  void a_public_method_the_contract_does_not_have_is_reported(
      String type, String problem, @TempDir Path copy) throws Exception {
    JsonNode surface = new ObjectMapper().readTree(ROOT.resolve("surface.map").toFile());
    List<String> files = new ArrayList<>(List.of("surface.map"));
    surface.get("files").forEach(file -> files.add(file.asText()));
    surface.get("codes").forEach(file -> files.add(file.asText()));
    for (String file : files) {
      Files.createDirectories(copy.resolve(file).getParent());
      Files.copy(ROOT.resolve(file), copy.resolve(file));
    }
    Path edited = copy.resolve("src/main/java/page/poli/sdk").resolve(type);
    String source = Files.readString(edited);
    // Right after the opening brace of the public class, not of a nested one.
    int start = source.indexOf('{', source.indexOf("\npublic final class ")) + 1;
    Files.writeString(
        edited,
        source.substring(0, start) + "\n  public void fakeMethod() {}\n" + source.substring(start));

    Result result = census(copy);

    assertThat(result.output().lines()).contains(problem);
    assertThat(result.exit()).isEqualTo(1);
  }

  private static Result census(Path directory) throws Exception {
    return ContractRepo.run(
        directory,
        Map.of(),
        python.toString(),
        census.resolve("census.py").toString(),
        "surface.map");
  }
}
