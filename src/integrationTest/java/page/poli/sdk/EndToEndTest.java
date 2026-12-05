package page.poli.sdk;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.DocumentPreviewResult;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.VerifyResult;

/**
 * End-to-end smoke against the deployed Poli Page API. Enabled only when {@code POLI_PAGE_API_KEY}
 * is present in the environment, so unit-only contributors aren't forced to set credentials.
 *
 * <p>Use a sandbox key ({@code pp_sandbox_…}): the API resolves the environment from the key, and
 * the {@code getting-started} project's {@code welcome} template is provisioned in every
 * organization's sandbox. Override the API URL with {@code POLI_PAGE_BASE_URL} (defaults to the
 * production URL). Runs via the {@code integration-tests} Maven profile: {@code ./mvnw -P
 * integration-tests verify}.
 */
@EnabledIfEnvironmentVariable(named = "POLI_PAGE_API_KEY", matches = "pp_.+")
class EndToEndTest {

  private static PoliPageClient newClient() {
    String apiKey = System.getenv("POLI_PAGE_API_KEY");
    String baseUrl = System.getenv("POLI_PAGE_BASE_URL");
    var builder = PoliPageClient.builder().apiKey(apiKey);
    if (baseUrl != null && !baseUrl.isBlank()) {
      builder.baseUrl(URI.create(baseUrl));
    }
    return builder.build();
  }

  private static RenderInput welcomeInput() {
    return RenderInput.builder()
        .project("getting-started")
        .template("welcome")
        .data(Map.of("name", "sdk-java integration test"))
        .build();
  }

  @Test
  void render_pdf_returns_non_empty_pdf_bytes() {
    byte[] pdf = newClient().render().pdf(welcomeInput());

    assertThat(pdf).hasSizeGreaterThan(1024);
    assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
  }

  @Test
  void render_document_returns_descriptor_with_presigned_url() {
    DocumentDescriptor doc = newClient().render().document(welcomeInput());

    assertThat(doc.documentId()).isNotBlank();
    assertThat(doc.presignedPdfUrl()).startsWith("https://");
    assertThat(doc.pageCount()).isPositive();
  }

  @Test
  void rendered_document_has_a_stored_html_preview() {
    PoliPageClient client = newClient();
    DocumentDescriptor doc = client.render().document(welcomeInput());

    assertThat(doc.environment()).isNotBlank();
    DocumentPreviewResult preview = client.documents().preview(doc.documentId());
    assertThat(preview.html()).contains("<");
  }

  @Test
  void proof_matches_the_descriptor_and_has_a_three_part_jws() {
    PoliPageClient client = newClient();
    DocumentDescriptor doc = client.render().document(welcomeInput());

    DocumentProofResult result = client.documents().proof(doc.documentId());

    assertThat(result.proof().hashes().pdfSha256()).isEqualTo(doc.sha256());
    assertThat(result.jws().split("\\.", -1)).hasSize(3);
  }

  @Test
  void verify_finds_the_rendered_pdf_and_not_a_zero_hash() {
    PoliPageClient client = newClient();
    DocumentDescriptor doc = client.render().document(welcomeInput());
    byte[] pdf = client.documents().downloadPdf(doc);

    VerifyResult found = client.documents().verifyBytes(pdf);
    VerifyResult none = client.documents().verify("0".repeat(64));

    assertThat(found.matches()).extracting("documentId").contains(doc.documentId());
    assertThat(none.matches()).isEmpty();
  }
}
