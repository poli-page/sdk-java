package page.poli.sdk;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.exception.PoliPageGoneException;
import page.poli.sdk.exception.PoliPageNotFoundException;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.DocumentPreviewResult;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.Thumbnail;
import page.poli.sdk.model.ThumbnailFormat;
import page.poli.sdk.model.ThumbnailOptions;
import page.poli.sdk.model.VerifyResult;

@WireMockTest
class DocumentsTest {

  private static final String TEST_KEY = "pp_sandbox_secret";
  private static final String DOC_ID = "doc_abc123";
  private static final String DOC_PATH = "/v1/documents/" + DOC_ID;

  private static final String DOC_JSON =
      "{"
          + "\"documentId\":\""
          + DOC_ID
          + "\","
          + "\"organizationId\":\"org_42\","
          + "\"environment\":\"sandbox\","
          + "\"format\":\"A4\","
          + "\"pageCount\":3,"
          + "\"sizeBytes\":42000,"
          + "\"createdAt\":\"2026-05-29T10:00:00Z\","
          + "\"metadata\":{},"
          + "\"presignedPdfUrl\":\"https://s3.example/doc_abc123.pdf\","
          + "\"expiresAt\":\"2026-05-29T10:15:00Z\""
          + "}";

  private static PoliPageClient newClient(WireMockRuntimeInfo wm) {
    return PoliPageClient.builder()
        .apiKey(TEST_KEY)
        .baseUrl(URI.create(wm.getHttpBaseUrl()))
        .maxRetries(0)
        .build();
  }

  // =================================================================
  // get(id)
  // =================================================================

  @Nested
  class Get {

    @Test
    void get_returns_parsed_descriptor(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(DOC_JSON)));

      DocumentDescriptor d = newClient(wm).documents().get(DOC_ID);

      assertThat(d.documentId()).isEqualTo(DOC_ID);
      assertThat(d.pageCount()).isEqualTo(3);
      assertThat(d.sizeBytes()).isEqualTo(42000L);
    }

    static Stream<Arguments> retentionFields() {
      return Stream.of(
          Arguments.of(
              "both fields",
              "\"deleteAfter\":\"2026-12-27T10:00:00.000Z\",\"storage\":\"ephemeral\",",
              Optional.of(Instant.parse("2026-12-27T10:00:00Z")),
              "ephemeral"),
          Arguments.of(
              "null deleteAfter, permanent storage",
              "\"deleteAfter\":null,\"storage\":\"permanent\",",
              Optional.empty(),
              "permanent"),
          Arguments.of(
              "unknown storage kept as is",
              "\"deleteAfter\":null,\"storage\":\"archival\",",
              Optional.empty(),
              "archival"),
          Arguments.of(
              "deleteAfter with an offset",
              "\"deleteAfter\":\"2026-12-27T11:00:00+01:00\",\"storage\":\"ephemeral\",",
              Optional.of(Instant.parse("2026-12-27T10:00:00Z")),
              "ephemeral"),
          Arguments.of("neither field (an older API)", "", Optional.empty(), null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"next week\"", "1798365600000"})
    void get_with_a_deleteAfter_that_is_not_an_iso_date_time_is_invalid_response(
        String deleteAfter, WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(
                          DOC_JSON.replace(
                              "\"metadata\":{},",
                              "\"metadata\":{},\"deleteAfter\":" + deleteAfter + ","))));

      assertThatThrownBy(() -> newClient(wm).documents().get(DOC_ID))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.INVALID_RESPONSE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("retentionFields")
    void get_reads_deleteAfter_and_storage(
        String name,
        String fields,
        Optional<Instant> deleteAfter,
        String storage,
        WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(
                          DOC_JSON.replace("\"metadata\":{},", "\"metadata\":{}," + fields))));

      DocumentDescriptor d = newClient(wm).documents().get(DOC_ID);

      assertThat(d.deleteAfter()).isEqualTo(deleteAfter);
      assertThat(d.storage()).isEqualTo(storage);
    }

    @Test
    void descriptor_serializes_deleteAfter_as_an_iso_string_with_a_plain_mapper() {
      DocumentDescriptor d =
          new DocumentDescriptor(
              "doc_x",
              "org",
              null,
              null,
              null,
              null,
              "sandbox",
              null,
              "A4",
              null,
              null,
              1,
              1L,
              null,
              "2026-01-01T00:00:00Z",
              java.util.Map.of(),
              Optional.of(Instant.parse("2026-12-27T10:00:00Z")),
              "ephemeral",
              "https://s3.example/x.pdf",
              "2026-01-01T00:15:00Z");

      var tree = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(d);

      assertThat(tree.get("deleteAfter").asText()).isEqualTo("2026-12-27T10:00:00Z");
      assertThat(tree.get("storage").asText()).isEqualTo("ephemeral");
      assertThat(d.diagnostics()).isNull();
    }

    @Test
    void descriptor_serializes_an_empty_deleteAfter_as_null_with_a_plain_mapper() {
      DocumentDescriptor d =
          new DocumentDescriptor(
              "doc_x",
              "org",
              null,
              null,
              null,
              null,
              "sandbox",
              null,
              "A4",
              null,
              null,
              1,
              1L,
              "2026-01-01T00:00:00Z",
              java.util.Map.of(),
              "https://s3.example/x.pdf",
              "2026-01-01T00:15:00Z");

      var tree = new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(d);

      assertThat(tree.has("deleteAfter")).isTrue();
      assertThat(tree.get("deleteAfter").isNull()).isTrue();
    }

    @Test
    void get_sends_bearer_token_and_no_content_type(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(DOC_JSON)));

      newClient(wm).documents().get(DOC_ID);

      verify(
          getRequestedFor(urlEqualTo(DOC_PATH))
              .withHeader(
                  "Authorization",
                  new com.github.tomakehurst.wiremock.matching.EqualToPattern("Bearer " + TEST_KEY))
              .withHeader(
                  "Accept",
                  new com.github.tomakehurst.wiremock.matching.EqualToPattern("application/json"))
              .withoutHeader("Content-Type")
              .withoutHeader("Idempotency-Key"));
    }

    @Test
    void get_404_throws_PoliPageNotFoundException(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(404)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"DOCUMENT_NOT_FOUND\",\"detail\":\"x\"}")));

      assertThatThrownBy(() -> newClient(wm).documents().get(DOC_ID))
          .isInstanceOf(PoliPageNotFoundException.class);
    }

    @Test
    void get_410_document_gone_throws_PoliPageGoneException(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(410)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"DOCUMENT_GONE\",\"detail\":\"deleted\"}")));

      assertThatThrownBy(() -> newClient(wm).documents().get(DOC_ID))
          .isInstanceOf(PoliPageGoneException.class)
          .satisfies(
              t ->
                  assertThat(((PoliPageGoneException) t).code())
                      .isEqualTo(PoliPageErrorCode.DOCUMENT_GONE));
    }

    @Test
    void get_decodes_any_environment_name(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(DOC_JSON.replace("\"sandbox\"", "\"staging\""))));

      assertThat(newClient(wm).documents().get(DOC_ID).environment()).isEqualTo("staging");
    }

    @Test
    void get_url_encodes_the_id(WireMockRuntimeInfo wm) {
      // "doc/with spaces+plus" → "doc%2Fwith%20spaces%2Bplus"
      String weirdId = "doc/with spaces+plus";
      String encodedPath = "/v1/documents/doc%2Fwith%20spaces%2Bplus";
      stubFor(
          get(urlEqualTo(encodedPath))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(DOC_JSON)));

      newClient(wm).documents().get(weirdId);

      verify(getRequestedFor(urlEqualTo(encodedPath)));
    }
  }

  // =================================================================
  // preview(id) — text/html + X-Document-Page-Count
  // =================================================================

  @Nested
  class Preview {

    private static final String PREVIEW_PATH = DOC_PATH + "/preview";

    @Test
    void preview_returns_html_and_page_count(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PREVIEW_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "text/html; charset=utf-8")
                      .withHeader("X-Document-Page-Count", "5")
                      .withBody("<html>preview body</html>")));

      DocumentPreviewResult result = newClient(wm).documents().preview(DOC_ID);

      assertThat(result.html()).isEqualTo("<html>preview body</html>");
      assertThat(result.pageCount()).isEqualTo(5);
    }

    @Test
    void preview_defaults_pageCount_to_zero_when_header_missing(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PREVIEW_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "text/html; charset=utf-8")
                      .withBody("<html></html>")));

      DocumentPreviewResult result = newClient(wm).documents().preview(DOC_ID);

      assertThat(result.pageCount()).isZero();
    }

    @Test
    void preview_defaults_pageCount_to_zero_when_header_malformed(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PREVIEW_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "text/html")
                      .withHeader("X-Document-Page-Count", "not-a-number")
                      .withBody("<html></html>")));

      DocumentPreviewResult result = newClient(wm).documents().preview(DOC_ID);

      assertThat(result.pageCount()).isZero();
    }

    @Test
    void preview_404_throws_PoliPageNotFoundException(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PREVIEW_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(404)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"DOCUMENT_NOT_FOUND\",\"detail\":\"x\"}")));

      assertThatThrownBy(() -> newClient(wm).documents().preview(DOC_ID))
          .isInstanceOf(PoliPageNotFoundException.class);
    }
  }

  // =================================================================
  // thumbnails(id, options) — body wrap + response unwrap
  // =================================================================

  @Nested
  class Thumbnails {

    private static final String THUMB_PATH = DOC_PATH + "/thumbnails";

    private static final String THUMB_RESPONSE_JSON =
        "{\"thumbnails\":["
            + "{\"page\":1,\"width\":320,\"height\":451,\"contentType\":\"image/png\",\"data\":\"aGVsbG8=\"},"
            + "{\"page\":2,\"width\":320,\"height\":451,\"contentType\":\"image/png\",\"data\":\"d29ybGQ=\"}"
            + "]}";

    private void stubThumbnailsOk() {
      stubFor(
          post(urlEqualTo(THUMB_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(THUMB_RESPONSE_JSON)));
    }

    @Test
    void thumbnails_returns_list_unwrapped_from_envelope(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      List<Thumbnail> result =
          newClient(wm)
              .documents()
              .thumbnails(DOC_ID, ThumbnailOptions.builder().width(320).build());

      assertThat(result).hasSize(2);
      assertThat(result.get(0).page()).isEqualTo(1);
      assertThat(result.get(0).data()).isEqualTo("aGVsbG8=");
      assertThat(result.get(1).page()).isEqualTo(2);
    }

    @Test
    void thumbnails_wraps_body_under_thumbnails_key(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      newClient(wm)
          .documents()
          .thumbnails(
              DOC_ID,
              ThumbnailOptions.builder()
                  .width(320)
                  .format(ThumbnailFormat.JPEG)
                  .quality(80)
                  .pages(List.of(1, 2))
                  .build());

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(
                  equalToJson(
                      "{\"thumbnails\":{"
                          + "\"width\":320,"
                          + "\"format\":\"jpeg\","
                          + "\"quality\":80,"
                          + "\"pages\":[1,2]"
                          + "}}")));
    }

    @Test
    void thumbnails_sends_only_the_set_options(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      newClient(wm).documents().thumbnails(DOC_ID, ThumbnailOptions.builder().width(640).build());

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(equalToJson("{\"thumbnails\":{\"width\":640}}")));
    }

    @Test
    void thumbnails_sends_each_option_on_its_own(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();
      Documents documents = newClient(wm).documents();

      documents.thumbnails(DOC_ID, ThumbnailOptions.builder().quality(70).build());
      documents.thumbnails(DOC_ID, ThumbnailOptions.builder().pages(List.of(2)).build());

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(equalToJson("{\"thumbnails\":{\"quality\":70}}")));
      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(equalToJson("{\"thumbnails\":{\"pages\":[2]}}")));
    }

    @Test
    void thumbnails_without_options_sends_empty_object(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      List<Thumbnail> result = newClient(wm).documents().thumbnails(DOC_ID);

      assertThat(result).hasSize(2);
      verify(postRequestedFor(urlEqualTo(THUMB_PATH)).withRequestBody(equalToJson("{}")));
    }

    @Test
    void thumbnails_with_no_option_set_sends_empty_object(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      newClient(wm).documents().thumbnails(DOC_ID, ThumbnailOptions.builder().build());

      verify(postRequestedFor(urlEqualTo(THUMB_PATH)).withRequestBody(equalToJson("{}")));
    }

    @Test
    void thumbnails_accepts_webp(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      newClient(wm)
          .documents()
          .thumbnails(DOC_ID, ThumbnailOptions.builder().format(ThumbnailFormat.WEBP).build());

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(equalToJson("{\"thumbnails\":{\"format\":\"webp\"}}")));
    }

    @Test
    void thumbnails_sends_out_of_range_options_unchecked(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      newClient(wm)
          .documents()
          .thumbnails(
              DOC_ID,
              ThumbnailOptions.builder()
                  .width(10)
                  .format(ThumbnailFormat.PNG)
                  .quality(500)
                  .pages(List.of(0))
                  .build());

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withRequestBody(
                  equalToJson(
                      "{\"thumbnails\":{\"width\":10,\"format\":\"png\","
                          + "\"quality\":500,\"pages\":[0]}}")));
    }

    @Test
    void thumbnails_uses_caller_supplied_idempotency_key(WireMockRuntimeInfo wm) {
      stubThumbnailsOk();

      ThumbnailOptions opts =
          ThumbnailOptions.builder()
              .width(640)
              .format(ThumbnailFormat.PNG)
              .idempotencyKey("thumb-key-7")
              .build();

      newClient(wm).documents().thumbnails(DOC_ID, opts);

      verify(
          postRequestedFor(urlEqualTo(THUMB_PATH))
              .withHeader(
                  "Idempotency-Key",
                  com.github.tomakehurst.wiremock.client.WireMock.equalTo("thumb-key-7")));
    }
  }

  // =================================================================
  // delete(id)
  // =================================================================

  @Nested
  class Delete {

    @Test
    void delete_sends_DELETE_to_documents_path(WireMockRuntimeInfo wm) {
      stubFor(delete(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(204)));

      newClient(wm).documents().delete(DOC_ID);

      verify(deleteRequestedFor(urlEqualTo(DOC_PATH)));
    }

    @Test
    void delete_returns_normally_on_200(WireMockRuntimeInfo wm) {
      stubFor(delete(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(200).withBody("{}")));

      // No exception → success
      newClient(wm).documents().delete(DOC_ID);
    }

    @Test
    void delete_is_idempotent_on_repeated_204(WireMockRuntimeInfo wm) {
      stubFor(delete(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(204)));

      PoliPageClient client = newClient(wm);
      client.documents().delete(DOC_ID);
      client.documents().delete(DOC_ID);

      verify(2, deleteRequestedFor(urlEqualTo(DOC_PATH)));
    }

    @Test
    void delete_404_throws_PoliPageNotFoundException(WireMockRuntimeInfo wm) {
      stubFor(
          delete(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(404)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"DOCUMENT_NOT_FOUND\",\"detail\":\"x\"}")));

      assertThatThrownBy(() -> newClient(wm).documents().delete(DOC_ID))
          .isInstanceOf(PoliPageNotFoundException.class);
    }
  }

  // =================================================================
  // baseUrl with a path prefix
  // =================================================================

  @Nested
  class BaseUrlWithPathPrefix {

    // Why: URI.resolve("/v1/...") against a base whose path is "/prefix" follows
    // RFC 3986 and replaces the path entirely, dropping the prefix. Real users
    // hit this when the SDK is pointed at a gateway that namespaces routes.
    private static final String PREFIX = "/gw/tenant-a";
    private static final String PREFIXED_DOC_PATH = PREFIX + DOC_PATH;

    private PoliPageClient prefixedClient(WireMockRuntimeInfo wm) {
      return PoliPageClient.builder()
          .apiKey(TEST_KEY)
          .baseUrl(URI.create(wm.getHttpBaseUrl() + PREFIX))
          .maxRetries(0)
          .build();
    }

    @Test
    void get_preserves_path_prefix(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PREFIXED_DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(DOC_JSON)));

      prefixedClient(wm).documents().get(DOC_ID);

      verify(getRequestedFor(urlEqualTo(PREFIXED_DOC_PATH)));
    }

    @Test
    void delete_preserves_path_prefix(WireMockRuntimeInfo wm) {
      stubFor(delete(urlEqualTo(PREFIXED_DOC_PATH)).willReturn(aResponse().withStatus(204)));

      prefixedClient(wm).documents().delete(DOC_ID);

      verify(deleteRequestedFor(urlEqualTo(PREFIXED_DOC_PATH)));
    }
  }

  // =================================================================
  // proof(id), verify(sha256), verifyBytes(bytes), verifyFile(path)
  // =================================================================

  @Nested
  class Integrity {

    private static final String ABC_SHA256 =
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String EMPTY_SHA256 =
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";
    private static final String VERIFY_PATH = "/v1/integrity/verify";
    private static final String PROOF_PATH = DOC_PATH + "/proof";

    private static final String MATCHES_JSON =
        "{\"matches\":[{\"documentId\":\"doc_1\",\"projectSlug\":null,"
            + "\"templateSlug\":\"invoice\",\"environment\":\"sandbox\","
            + "\"createdAt\":\"2026-05-29T10:00:00Z\",\"state\":\"archived\",\"extra\":1}]}";

    private static final String PROOF_JSON =
        "{\"proof\":{\"iss\":\"https://api.poli.page\",\"iat\":1780000000,"
            + "\"type\":\"poli-page.document-proof\",\"version\":2,\"seal\":{\"ref\":\"s\"},"
            + "\"document\":{\"id\":\"doc_abc123\",\"organizationId\":\"org_42\","
            + "\"projectId\":null,\"projectSlug\":null,\"templateSlug\":\"invoice\","
            + "\"environment\":\"sandbox\",\"createdAt\":\"2026-05-29T10:00:00Z\","
            + "\"pageCount\":3,\"sizeBytes\":42000,\"format\":\"A4\",\"state\":\"quarantined\"},"
            + "\"hashes\":{\"pdfSha256\":\""
            + ABC_SHA256
            + "\",\"dataSha256\":null,\"bundleHash\":null},\"engineVersion\":null},"
            + "\"jws\":\"a.b.c\"}";

    private void stubVerify() {
      stubFor(
          post(urlEqualTo(VERIFY_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(MATCHES_JSON)));
    }

    private static String body(String sha256) {
      return "{\"sha256\":\"" + sha256 + "\"}";
    }

    private static PoliPageClient retryingClient(WireMockRuntimeInfo wm) {
      return PoliPageClient.builder()
          .apiKey(TEST_KEY)
          .baseUrl(URI.create(wm.getHttpBaseUrl()))
          .maxRetries(2)
          .retryDelay(Duration.ofMillis(1))
          .build();
    }

    private void assertNoRequestSent() {
      verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void verifyBytes_of_abc_sends_its_sha256(WireMockRuntimeInfo wm) {
      stubVerify();

      VerifyResult result =
          newClient(wm).documents().verifyBytes("abc".getBytes(StandardCharsets.US_ASCII));

      verify(
          postRequestedFor(urlEqualTo(VERIFY_PATH))
              .withRequestBody(equalToJson(body(ABC_SHA256), false, false))
              .withHeader(
                  "Idempotency-Key",
                  new com.github.tomakehurst.wiremock.matching.AnythingPattern()));
      assertThat(result.matches()).hasSize(1);
      assertThat(result.matches().get(0).documentId()).isEqualTo("doc_1");
      assertThat(result.matches().get(0).projectSlug()).isNull();
      assertThat(result.matches().get(0).state()).isEqualTo("archived");
    }

    @Test
    void verifyBytes_of_zero_bytes_sends_the_empty_sha256(WireMockRuntimeInfo wm) {
      stubVerify();

      newClient(wm).documents().verifyBytes(new byte[0]);

      verify(
          postRequestedFor(urlEqualTo(VERIFY_PATH))
              .withRequestBody(equalToJson(body(EMPTY_SHA256), false, false)));
    }

    @Test
    void verifyFile_hashes_the_file_and_returns_the_matches(
        WireMockRuntimeInfo wm, @TempDir Path tmp) throws IOException {
      stubVerify();
      Path file = tmp.resolve("abc.pdf");
      Files.write(file, "abc".getBytes(StandardCharsets.US_ASCII));

      VerifyResult result = newClient(wm).documents().verifyFile(file);

      verify(
          postRequestedFor(urlEqualTo(VERIFY_PATH))
              .withRequestBody(equalToJson(body(ABC_SHA256), false, false)));
      assertThat(result.matches()).extracting("documentId").containsExactly("doc_1");
    }

    @Test
    void verifyFile_of_a_file_larger_than_the_read_buffer_hashes_every_byte(
        WireMockRuntimeInfo wm, @TempDir Path tmp) throws Exception {
      stubVerify();
      byte[] content = new byte[300_000];
      for (int i = 0; i < content.length; i++) {
        content[i] = (byte) (i * 31);
      }
      Path file = tmp.resolve("big.pdf");
      Files.write(file, content);
      String expected =
          HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));

      newClient(wm).documents().verifyFile(file);

      verify(
          postRequestedFor(urlEqualTo(VERIFY_PATH))
              .withRequestBody(equalToJson(body(expected), false, false)));
    }

    @Test
    void verifyFile_of_a_missing_file_is_io_error_and_sends_no_request(
        WireMockRuntimeInfo wm, @TempDir Path tmp) {
      Path missing = tmp.resolve("nope.pdf");
      List<Throwable> errors = new ArrayList<>();
      PoliPageClient client =
          PoliPageClient.builder()
              .apiKey(TEST_KEY)
              .baseUrl(URI.create(wm.getHttpBaseUrl()))
              .maxRetries(0)
              .onError(errors::add)
              .build();

      assertThatThrownBy(() -> client.documents().verifyFile(missing))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> {
                assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR);
                assertThat(e.statusCode()).isZero();
                assertThat(e.getMessage())
                    .startsWith("Failed to read file: " + missing + ": ")
                    .hasSizeGreaterThan(("Failed to read file: " + missing + ": ").length());
                assertThat(e.getCause()).isInstanceOf(IOException.class);
                assertThat(e.isRetryable()).isFalse();
              });
      assertThat(errors).hasSize(1);
      assertNoRequestSent();
    }

    @Test
    void verifyFile_of_a_directory_is_io_error_not_a_regular_file(
        WireMockRuntimeInfo wm, @TempDir Path tmp) {
      assertThatThrownBy(() -> newClient(wm).documents().verifyFile(tmp))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> {
                assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR);
                assertThat(e.statusCode()).isZero();
                assertThat(e.getMessage())
                    .isEqualTo("Failed to read file: " + tmp + ": not a regular file");
                assertThat(e.isRetryable()).isFalse();
              });
      assertNoRequestSent();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void verifyFile_of_a_fifo_is_io_error_and_does_not_hang(
        WireMockRuntimeInfo wm, @TempDir Path tmp) throws Exception {
      Path fifo = tmp.resolve("pipe");
      Process mkfifo = new ProcessBuilder("mkfifo", fifo.toString()).start();
      Assumptions.assumeTrue(mkfifo.waitFor() == 0, "mkfifo is not available");

      assertTimeoutPreemptively(
          Duration.ofSeconds(5),
          () ->
              assertThatThrownBy(() -> newClient(wm).documents().verifyFile(fifo))
                  .isInstanceOfSatisfying(
                      PoliPageException.class,
                      e -> {
                        assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR);
                        assertThat(e.getMessage())
                            .isEqualTo("Failed to read file: " + fifo + ": not a regular file");
                      }));
      assertNoRequestSent();
    }

    @Test
    void verifyFile_with_the_interrupt_flag_set_is_aborted_and_sends_no_request(
        WireMockRuntimeInfo wm, @TempDir Path tmp) throws IOException {
      Path file = tmp.resolve("abc.pdf");
      Files.write(file, "abc".getBytes(StandardCharsets.US_ASCII));
      List<Throwable> errors = new ArrayList<>();
      PoliPageClient client =
          PoliPageClient.builder()
              .apiKey(TEST_KEY)
              .baseUrl(URI.create(wm.getHttpBaseUrl()))
              .maxRetries(0)
              .onError(errors::add)
              .build();

      Thread.currentThread().interrupt();
      try {
        assertThatThrownBy(() -> client.documents().verifyFile(file))
            .isInstanceOfSatisfying(
                PoliPageException.class,
                e -> {
                  assertThat(e.code()).isEqualTo(PoliPageErrorCode.ABORTED);
                  assertThat(e.getMessage()).isEqualTo("Request was aborted");
                  assertThat(e.isRetryable()).isFalse();
                });
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
      } finally {
        Thread.interrupted(); // clear the flag for the next test
      }
      assertThat(errors).hasSize(1);
      assertNoRequestSent();
    }

    @Test
    void the_descriptor_constructor_without_sha256_keeps_working_with_a_null_sha256() {
      DocumentDescriptor d =
          new DocumentDescriptor(
              "doc_x",
              "org",
              null,
              null,
              null,
              null,
              "sandbox",
              null,
              "A4",
              null,
              null,
              1,
              1L,
              "2026-01-01T00:00:00Z",
              java.util.Map.of(),
              "https://s3.example/x.pdf",
              "2026-01-01T00:15:00Z");

      assertThat(d.sha256()).isNull();
      assertThat(d.deleteAfter()).isEmpty();
      assertThat(d.storage()).isNull();
      assertThat(d.diagnostics()).isNull();
      assertThat(d.sizeBytes()).isEqualTo(1L);
      assertThat(d.createdAt()).isEqualTo("2026-01-01T00:00:00Z");
    }

    @Test
    void verifyFile_of_a_missing_path_with_the_interrupt_flag_set_is_aborted_not_io_error(
        WireMockRuntimeInfo wm, @TempDir Path tmp) {
      Path missing = tmp.resolve("nope.pdf");
      List<Throwable> errors = new ArrayList<>();
      PoliPageClient client =
          PoliPageClient.builder()
              .apiKey(TEST_KEY)
              .baseUrl(URI.create(wm.getHttpBaseUrl()))
              .maxRetries(0)
              .onError(errors::add)
              .build();

      Thread.currentThread().interrupt();
      try {
        assertThatThrownBy(() -> client.documents().verifyFile(missing))
            .isInstanceOfSatisfying(
                PoliPageException.class,
                e -> {
                  assertThat(e.code()).isEqualTo(PoliPageErrorCode.ABORTED);
                  assertThat(e.getMessage()).isEqualTo("Request was aborted");
                });
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
      } finally {
        Thread.interrupted(); // clear the flag for the next test
      }
      assertThat(errors).hasSize(1);
      assertNoRequestSent();
    }

    private void stubDescriptor(String body) {
      stubFor(
          get(urlEqualTo(DOC_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(body)));
    }

    @Test
    void descriptor_with_null_sha256_is_read_with_null(WireMockRuntimeInfo wm) {
      stubDescriptor(
          DOC_JSON.replace("\"sizeBytes\":42000,", "\"sizeBytes\":42000,\"sha256\":null,"));

      assertThat(newClient(wm).documents().get(DOC_ID).sha256()).isNull();
    }

    @Test
    void descriptor_without_sha256_key_is_read_with_null(WireMockRuntimeInfo wm) {
      stubDescriptor(DOC_JSON);

      assertThat(newClient(wm).documents().get(DOC_ID).sha256()).isNull();
    }

    @Test
    void descriptor_with_sha256_exposes_it(WireMockRuntimeInfo wm) {
      stubDescriptor(
          DOC_JSON.replace(
              "\"sizeBytes\":42000,", "\"sizeBytes\":42000,\"sha256\":\"" + ABC_SHA256 + "\","));

      assertThat(newClient(wm).documents().get(DOC_ID).sha256()).isEqualTo(ABC_SHA256);
    }

    @Test
    void proof_with_a_non_json_body_is_invalid_response(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PROOF_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "text/plain")
                      .withBody("not json")));

      assertThatThrownBy(() -> newClient(wm).documents().proof(DOC_ID))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> {
                assertThat(e.code()).isEqualTo(PoliPageErrorCode.INVALID_RESPONSE);
                assertThat(e.getMessage()).isEqualTo("Invalid response: HTTP 200 body is not JSON");
              });
    }

    @Test
    void proof_reads_the_known_fields_and_keeps_unknown_values(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PROOF_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(PROOF_JSON)));

      DocumentProofResult result = newClient(wm).documents().proof(DOC_ID);

      assertThat(result.jws()).isEqualTo("a.b.c");
      assertThat(result.proof().version()).isEqualTo(2);
      assertThat(result.proof().document().state()).isEqualTo("quarantined");
      assertThat(result.proof().document().projectId()).isNull();
      assertThat(result.proof().hashes().pdfSha256()).isEqualTo(ABC_SHA256);
      assertThat(result.proof().engineVersion()).isNull();
      verify(getRequestedFor(urlEqualTo(PROOF_PATH)).withoutHeader("Idempotency-Key"));
    }

    @Test
    void proof_encodes_the_id_as_one_path_segment(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo("/v1/documents/a%2Fb%20c/proof"))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withHeader("Content-Type", "application/json")
                      .withBody(PROOF_JSON)));

      assertThat(newClient(wm).documents().proof("a/b c").jws()).isEqualTo("a.b.c");
    }

    @Test
    void proof_not_available_is_a_404_that_is_not_retried(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PROOF_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(404)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"PROOF_NOT_AVAILABLE\",\"detail\":\"x\"}")));

      assertThatThrownBy(() -> retryingClient(wm).documents().proof(DOC_ID))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.PROOF_NOT_AVAILABLE));
      verify(1, getRequestedFor(urlEqualTo(PROOF_PATH)));
    }

    @Test
    void proof_signing_unavailable_is_retried_like_any_5xx(WireMockRuntimeInfo wm) {
      stubFor(
          get(urlEqualTo(PROOF_PATH))
              .willReturn(
                  aResponse()
                      .withStatus(503)
                      .withHeader("Content-Type", "application/json")
                      .withBody("{\"error\":\"PROOF_SIGNING_UNAVAILABLE\",\"detail\":\"x\"}")));

      assertThatThrownBy(() -> retryingClient(wm).documents().proof(DOC_ID))
          .isInstanceOfSatisfying(
              PoliPageException.class,
              e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.PROOF_SIGNING_UNAVAILABLE));
      verify(3, getRequestedFor(urlEqualTo(PROOF_PATH)));
    }

    @Test
    void verify_sends_the_hash_as_given_without_validating_it(WireMockRuntimeInfo wm) {
      stubVerify();

      newClient(wm).documents().verify("ABC");

      verify(
          postRequestedFor(urlEqualTo(VERIFY_PATH))
              .withRequestBody(equalToJson(body("ABC"), false, false)));
    }
  }
}
