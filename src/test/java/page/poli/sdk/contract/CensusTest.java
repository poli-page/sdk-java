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
import page.poli.sdk.contract.ContractRepo.Result;

/**
 * The shared census of <a
 * href="https://github.com/poli-page/api-contract">poli-page/api-contract</a> compares the public
 * methods, params and error codes that {@code surface.map} points at with the contract, both ways.
 *
 * <p>The census is fetched from the commit {@code api-contract.pin} names and runs in a virtual
 * environment under {@code target/}. It needs Python 3.9 or later ({@code POLI_PYTHON} names
 * another interpreter than the default), network access and {@code POLI_CONTRACT}.
 *
 * <p>The census reads the render, documents and auth facades. The contract has no namespace for the
 * methods of {@code PoliPageClient} itself, such as {@code renderToFile}: they are not checked.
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

  private static Result census(Path directory) throws Exception {
    return ContractRepo.run(
        directory,
        Map.of(),
        python.toString(),
        census.resolve("census.py").toString(),
        "surface.map");
  }
}
