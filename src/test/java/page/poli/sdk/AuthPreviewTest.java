package page.poli.sdk;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import page.poli.sdk.exception.PoliPageAuthException;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentPreviewResult;
import page.poli.sdk.model.Identity;

/** {@code auth().whoami()} and {@code render().preview(input)}, blocking and async. */
@WireMockTest
class AuthPreviewTest {

  private static final String IDENTITY_JSON =
      """
      {"auth":{"mode":"api-key","keyType":"service","environment":"sandbox","role":null,
               "expiresAt":"2027-03-01T00:00:00.000Z","projects":["p1","p2"],
               "serviceAccount":{"id":"sa-1","name":"Billing"},"extra":1},
       "user":{"id":"u1","email":"a@b.c","name":"A","username":null},
       "key":{"id":"k1","name":"Billing service","prefix":"pp_sandbox_",
              "preview":"pp_sandbox_3f9a...d7e8","createdAt":"2026-09-29T10:00:00.000Z",
              "lastUsedAt":null},
       "org":{"id":"o1","slug":"acme","name":"Acme","tier":"pro","lifecycleStatus":"active"}}
      """;
  private static final String HTML = "<html><body><div>Facture n° 1</div></body></html>";

  private static PoliPageClient newClient(WireMockRuntimeInfo wm) {
    return PoliPageClient.builder()
        .apiKey("pp_sandbox_secret")
        .baseUrl(URI.create(wm.getHttpBaseUrl()))
        .maxRetries(0)
        .build();
  }

  private static RenderInput input() {
    return RenderInput.builder()
        .project("billing")
        .template("invoice")
        .data(Map.of("invoiceNumber", "INV-001"))
        .build();
  }

  private static void stubIdentity() {
    stubFor(
        get(urlEqualTo("/v1/me"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(IDENTITY_JSON)));
  }

  private static void stubPreview(String pageCount) {
    var response =
        aResponse().withStatus(200).withHeader("Content-Type", "text/html; charset=utf-8");
    if (pageCount != null) {
      response.withHeader("X-Document-Page-Count", pageCount);
    }
    stubFor(
        post(urlEqualTo("/v1/preview"))
            .willReturn(response.withBody(HTML.getBytes(StandardCharsets.UTF_8))));
  }

  private static void assertIdentity(Identity identity) {
    assertThat(identity.auth().mode()).isEqualTo("api-key");
    assertThat(identity.auth().keyType()).isEqualTo("service");
    assertThat(identity.auth().environment()).isEqualTo("sandbox");
    assertThat(identity.auth().role()).isNull();
    assertThat(identity.auth().expiresAt()).isEqualTo("2027-03-01T00:00:00.000Z");
    assertThat(identity.auth().projects()).isEqualTo(List.of("p1", "p2"));
    assertThat(identity.auth().serviceAccount().name()).isEqualTo("Billing");
    assertThat(identity.key().preview()).isEqualTo("pp_sandbox_3f9a...d7e8");
    assertThat(identity.key().lastUsedAt()).isNull();
    assertThat(identity.org().slug()).isEqualTo("acme");
    assertThat(identity.org().lifecycleStatus()).isEqualTo("active");
  }

  @Test
  void whoami_gets_v1_me_with_the_key_and_no_idempotency_key(WireMockRuntimeInfo wm) {
    stubIdentity();

    assertIdentity(newClient(wm).auth().whoami());

    verify(
        getRequestedFor(urlEqualTo("/v1/me"))
            .withHeader("Authorization", equalTo("Bearer pp_sandbox_secret"))
            .withHeader("Idempotency-Key", absent()));
  }

  @Test
  void whoami_async_returns_the_same_identity(WireMockRuntimeInfo wm) {
    stubIdentity();

    assertIdentity(newClient(wm).authAsync().whoami().join());
  }

  @Test
  void whoami_raises_the_api_error(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo("/v1/me"))
            .willReturn(
                aResponse()
                    .withStatus(401)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\":\"INVALID_API_KEY\",\"detail\":\"bad key\"}")));
    PoliPageClient client = newClient(wm);

    assertThatThrownBy(() -> client.auth().whoami())
        .isInstanceOfSatisfying(
            PoliPageAuthException.class, e -> assertThat(e.code()).isEqualTo("INVALID_API_KEY"));
    assertThatThrownBy(() -> client.authAsync().whoami().join())
        .isInstanceOf(CompletionException.class)
        .hasCauseInstanceOf(PoliPageAuthException.class);
  }

  @Test
  void preview_posts_the_input_to_v1_preview_and_reads_html_and_page_count(WireMockRuntimeInfo wm) {
    stubPreview("2");

    DocumentPreviewResult result = newClient(wm).render().preview(input());

    assertThat(result).isEqualTo(new DocumentPreviewResult(HTML, 2));
    verify(
        postRequestedFor(urlEqualTo("/v1/preview"))
            .withHeader("Authorization", equalTo("Bearer pp_sandbox_secret"))
            .withHeader("Idempotency-Key", matching(".+"))
            .withRequestBody(
                equalToJson(
                    "{\"project\":\"billing\",\"template\":\"invoice\","
                        + "\"data\":{\"invoiceNumber\":\"INV-001\"}}")));
  }

  @Test
  void preview_async_returns_the_same_result(WireMockRuntimeInfo wm) {
    stubPreview("3");

    assertThat(newClient(wm).renderAsync().preview(input()).join())
        .isEqualTo(new DocumentPreviewResult(HTML, 3));
  }

  @Test
  void preview_page_count_is_zero_when_the_header_is_missing(WireMockRuntimeInfo wm) {
    stubPreview(null);

    assertThat(newClient(wm).render().preview(input()).pageCount()).isZero();
  }
}
