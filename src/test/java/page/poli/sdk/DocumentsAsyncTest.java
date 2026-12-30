package page.poli.sdk;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.exception.PoliPageGoneException;
import page.poli.sdk.exception.PoliPageNotFoundException;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.DocumentPreviewResult;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.Thumbnail;
import page.poli.sdk.model.ThumbnailOptions;
import page.poli.sdk.model.VerifyResult;

@WireMockTest
class DocumentsAsyncTest {

  private static final String TEST_KEY = "pp_sandbox_secret";
  private static final String DOC_ID = "doc_async";
  private static final String DOC_PATH = "/v1/documents/" + DOC_ID;

  private static final String DOC_JSON =
      "{"
          + "\"documentId\":\""
          + DOC_ID
          + "\","
          + "\"organizationId\":\"org_42\","
          + "\"environment\":\"sandbox\","
          + "\"format\":\"A4\","
          + "\"pageCount\":1,"
          + "\"sizeBytes\":100,"
          + "\"createdAt\":\"2026-05-29T10:00:00Z\","
          + "\"metadata\":{},"
          + "\"presignedPdfUrl\":\"https://s3.example/x.pdf\","
          + "\"expiresAt\":\"2026-05-29T10:15:00Z\""
          + "}";

  private static PoliPageClient newClient(WireMockRuntimeInfo wm) {
    return PoliPageClient.builder()
        .apiKey(TEST_KEY)
        .baseUrl(URI.create(wm.getHttpBaseUrl()))
        .maxRetries(0)
        .build();
  }

  @Test
  void get_returns_descriptor_via_future(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(DOC_JSON)));

    DocumentDescriptor d = newClient(wm).documentsAsync().get(DOC_ID).join();

    assertThat(d.documentId()).isEqualTo(DOC_ID);
  }

  @Test
  void preview_assembles_html_and_pageCount_via_future(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH + "/preview"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/html")
                    .withHeader("X-Document-Page-Count", "7")
                    .withBody("<html>p</html>")));

    DocumentPreviewResult r = newClient(wm).documentsAsync().preview(DOC_ID).join();

    assertThat(r.html()).isEqualTo("<html>p</html>");
    assertThat(r.pageCount()).isEqualTo(7);
  }

  @Test
  void thumbnails_wraps_and_unwraps_via_future(WireMockRuntimeInfo wm) {
    stubFor(
        post(urlEqualTo(DOC_PATH + "/thumbnails"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"thumbnails\":["
                            + "{\"page\":1,\"width\":320,\"height\":451,"
                            + "\"contentType\":\"image/png\",\"data\":\"aGVsbG8=\"}"
                            + "]}")));

    List<Thumbnail> result =
        newClient(wm)
            .documentsAsync()
            .thumbnails(DOC_ID, ThumbnailOptions.builder().shortSide(320).build())
            .join();

    assertThat(result).hasSize(1);
    assertThat(result.get(0).data()).isEqualTo("aGVsbG8=");

    verify(
        postRequestedFor(urlEqualTo(DOC_PATH + "/thumbnails"))
            .withRequestBody(equalToJson("{\"thumbnails\":{\"shortSide\":320}}")));
  }

  @Test
  void thumbnails_without_options_sends_empty_object_via_future(WireMockRuntimeInfo wm) {
    stubFor(
        post(urlEqualTo(DOC_PATH + "/thumbnails"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"thumbnails\":[]}")));

    List<Thumbnail> result = newClient(wm).documentsAsync().thumbnails(DOC_ID).join();

    assertThat(result).isEmpty();
    verify(
        postRequestedFor(urlEqualTo(DOC_PATH + "/thumbnails")).withRequestBody(equalToJson("{}")));
  }

  @Test
  void delete_completes_with_null_value_on_success(WireMockRuntimeInfo wm) {
    stubFor(delete(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(204)));

    Void result = newClient(wm).documentsAsync().delete(DOC_ID).join();

    // CompletableFuture<Void> always completes with null on success.
    assertThat(result).isNull();
  }

  @Test
  void error_wraps_in_CompletionException_with_typed_cause(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\":\"DOCUMENT_NOT_FOUND\",\"detail\":\"x\"}")));

    assertThatThrownBy(() -> newClient(wm).documentsAsync().get(DOC_ID).join())
        .isInstanceOf(CompletionException.class)
        .hasCauseInstanceOf(PoliPageNotFoundException.class);
  }

  @Test
  void get_410_wraps_in_CompletionException_with_PoliPageGoneException(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(
                aResponse()
                    .withStatus(410)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\":\"DOCUMENT_GONE\",\"detail\":\"deleted\"}")));

    assertThatThrownBy(() -> newClient(wm).documentsAsync().get(DOC_ID).join())
        .isInstanceOf(CompletionException.class)
        .hasCauseInstanceOf(PoliPageGoneException.class);
  }

  // -- document integrity ------------------------------------------------

  private static final String ABC_SHA256 =
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
  private static final String VERIFY_PATH = "/v1/integrity/verify";

  private static void stubVerify() {
    stubFor(
        post(urlEqualTo(VERIFY_PATH))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"matches\":[{\"documentId\":\"doc_1\",\"projectSlug\":null,"
                            + "\"templateSlug\":null,\"environment\":\"sandbox\","
                            + "\"createdAt\":\"2026-05-29T10:00:00Z\",\"state\":\"available\"}]}")));
  }

  @Test
  void verifyBytes_sends_the_sha256_via_future(WireMockRuntimeInfo wm) {
    stubVerify();

    VerifyResult result =
        newClient(wm)
            .documentsAsync()
            .verifyBytes("abc".getBytes(StandardCharsets.US_ASCII))
            .join();

    verify(
        postRequestedFor(urlEqualTo(VERIFY_PATH))
            .withRequestBody(equalToJson("{\"sha256\":\"" + ABC_SHA256 + "\"}", false, false)));
    assertThat(result.matches()).extracting("documentId").containsExactly("doc_1");
  }

  @Test
  void verifyFile_hashes_the_file_via_future(WireMockRuntimeInfo wm, @TempDir Path tmp)
      throws IOException {
    stubVerify();
    Path file = tmp.resolve("abc.pdf");
    Files.write(file, "abc".getBytes(StandardCharsets.US_ASCII));

    VerifyResult result = newClient(wm).documentsAsync().verifyFile(file).join();

    verify(
        postRequestedFor(urlEqualTo(VERIFY_PATH))
            .withRequestBody(equalToJson("{\"sha256\":\"" + ABC_SHA256 + "\"}", false, false)));
    assertThat(result.matches()).hasSize(1);
  }

  @Test
  void verifyFile_of_a_missing_file_completes_with_io_error_and_sends_no_request(
      WireMockRuntimeInfo wm, @TempDir Path tmp) {
    Path missing = tmp.resolve("nope.pdf");

    assertThatThrownBy(() -> newClient(wm).documentsAsync().verifyFile(missing).join())
        .isInstanceOf(CompletionException.class)
        .cause()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> {
              assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR);
              String prefix = "Failed to read file: " + missing + ": ";
              assertThat(e.getMessage()).startsWith(prefix).hasSizeGreaterThan(prefix.length());
              assertThat(e.getCause()).isInstanceOf(IOException.class);
            });
    verify(0, anyRequestedFor(anyUrl()));
  }

  @Test
  void verifyFile_of_a_directory_completes_with_io_error(
      WireMockRuntimeInfo wm, @TempDir Path tmp) {
    assertThatThrownBy(() -> newClient(wm).documentsAsync().verifyFile(tmp).join())
        .isInstanceOf(CompletionException.class)
        .cause()
        .hasMessage("Failed to read file: " + tmp + ": not a regular file");
    verify(0, anyRequestedFor(anyUrl()));
  }

  @Test
  void proof_with_a_non_json_body_completes_with_invalid_response(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH + "/proof"))
            .willReturn(aResponse().withStatus(200).withBody("not json")));

    assertThatThrownBy(() -> newClient(wm).documentsAsync().proof(DOC_ID).join())
        .isInstanceOf(CompletionException.class)
        .cause()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.INVALID_RESPONSE));
  }

  @Test
  void proof_returns_the_result_via_future(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH + "/proof"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"proof\":{\"iss\":\"i\",\"iat\":1,\"type\":\"t\",\"version\":1,"
                            + "\"document\":{\"id\":\"d\",\"organizationId\":\"o\","
                            + "\"projectId\":null,\"projectSlug\":null,\"templateSlug\":null,"
                            + "\"environment\":\"sandbox\",\"createdAt\":\"c\",\"pageCount\":1,"
                            + "\"sizeBytes\":2,\"format\":\"A4\",\"state\":\"available\"},"
                            + "\"hashes\":{\"pdfSha256\":\""
                            + ABC_SHA256
                            + "\",\"dataSha256\":null,\"bundleHash\":null},"
                            + "\"engineVersion\":null},\"jws\":\"a.b.c\"}")));

    DocumentProofResult result = newClient(wm).documentsAsync().proof(DOC_ID).join();

    assertThat(result.jws()).isEqualTo("a.b.c");
    assertThat(result.proof().hashes().pdfSha256()).isEqualTo(ABC_SHA256);
  }
}
