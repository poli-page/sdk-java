package page.poli.sdk;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import page.poli.sdk.exception.PoliPageException;

@WireMockTest
class HookEventsAsyncTest {

  private static final String DOC_PATH = "/v1/documents/doc_x";
  private static final String DOC_JSON =
      "{\"documentId\":\"doc_x\",\"organizationId\":\"o\",\"environment\":\"sandbox\","
          + "\"format\":\"A4\",\"pageCount\":1,\"sizeBytes\":1,"
          + "\"createdAt\":\"2026-01-01T00:00:00Z\",\"metadata\":{},"
          + "\"presignedPdfUrl\":\"https://x\",\"expiresAt\":\"2026-01-01T00:15:00Z\"}";

  @Test
  void onRequest_fires_once_per_async_attempt(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBody(DOC_JSON)));

    List<RequestEvent> events = new ArrayList<>();
    PoliPageClient client =
        PoliPageClient.builder()
            .apiKey("pp_sandbox_x")
            .baseUrl(URI.create(wm.getHttpBaseUrl()))
            .maxRetries(0)
            .onRequest(events::add)
            .build();

    client.documentsAsync().get("doc_x").join();

    assertThat(events).hasSize(1);
    assertThat(events.get(0).method()).isEqualTo("GET");
    assertThat(events.get(0).url()).isEqualTo(wm.getHttpBaseUrl() + DOC_PATH);
    assertThat(events.get(0).attempt()).isEqualTo(1);
  }

  @Test
  void onResponse_fires_on_async_observed_response(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withHeader("x-request-id", "req_async_1")
                    .withBody(DOC_JSON)));

    List<ResponseEvent> events = new ArrayList<>();
    PoliPageClient client =
        PoliPageClient.builder()
            .apiKey("pp_sandbox_x")
            .baseUrl(URI.create(wm.getHttpBaseUrl()))
            .maxRetries(0)
            .onResponse(events::add)
            .build();

    client.documentsAsync().get("doc_x").join();

    assertThat(events).hasSize(1);
    assertThat(events.get(0).status()).isEqualTo(200);
    assertThat(events.get(0).requestId()).isEqualTo("req_async_1");
  }

  private static PoliPageClient clientWithErrors(WireMockRuntimeInfo wm, List<Throwable> errors) {
    return PoliPageClient.builder()
        .apiKey("pp_sandbox_x")
        .baseUrl(URI.create(wm.getHttpBaseUrl()))
        .maxRetries(0)
        .onError(errors::add)
        .build();
  }

  @Test
  void onError_fires_once_before_a_failed_async_call_completes(WireMockRuntimeInfo wm) {
    stubFor(get(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(404)));
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    List<Throwable> seenOnCompletion = new CopyOnWriteArrayList<>();

    CompletableFuture<?> future =
        clientWithErrors(wm, errors)
            .documentsAsync()
            .get("doc_x")
            .whenComplete((value, error) -> seenOnCompletion.addAll(errors));

    assertThatThrownBy(future::join).cause().isInstanceOf(PoliPageException.class);
    assertThat(seenOnCompletion).as("onError had fired").hasSize(1);
    assertThat(errors).as("once").containsExactlyElementsOf(seenOnCompletion);
  }

  @Test
  void onError_fires_once_before_a_cancelled_async_call_completes(WireMockRuntimeInfo wm) {
    stubFor(
        get(urlEqualTo(DOC_PATH))
            .willReturn(aResponse().withStatus(200).withBody(DOC_JSON).withFixedDelay(5_000)));
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    List<Throwable> seenOnCompletion = new CopyOnWriteArrayList<>();
    CompletableFuture<?> call = clientWithErrors(wm, errors).documentsAsync().get("doc_x");
    call.whenComplete((value, error) -> seenOnCompletion.addAll(errors));

    assertThat(call.cancel(true)).isTrue();

    assertThat(seenOnCompletion).as("onError had fired").hasSize(1);
    assertThat(seenOnCompletion.get(0))
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.ABORTED));
    assertThat(errors).as("once").containsExactlyElementsOf(seenOnCompletion);
  }

  /** A 404 fails in the retry loop; a 2xx body that is not JSON fails in the parsing step. */
  @ParameterizedTest(name = "HTTP {0}")
  @CsvSource({"404, ''", "200, <html>captive portal</html>"})
  void a_cancel_while_a_failure_fires_on_error_loses_to_that_failure(
      int status, String body, WireMockRuntimeInfo wm) throws InterruptedException {
    stubFor(get(urlEqualTo(DOC_PATH)).willReturn(aResponse().withStatus(status).withBody(body)));
    BlockingOnError hook = new BlockingOnError();
    CompletableFuture<?> call = hook.client(wm).documentsAsync().get("doc_x");
    assertThat(hook.inHook.await(5, TimeUnit.SECONDS)).as("the failure fires onError").isTrue();

    assertThat(call.cancel(true)).as("the failure already settling wins").isFalse();
    hook.release.countDown();

    assertThatThrownBy(call::join)
        .cause()
        .isInstanceOfSatisfying(
            PoliPageException.class, e -> assertThat(e.statusCode()).isEqualTo(status));
    assertThat(hook.errors)
        .as("onError fired once, with the call's failure")
        .singleElement()
        .isInstanceOfSatisfying(
            PoliPageException.class, e -> assertThat(e.statusCode()).isEqualTo(status));
    assertThat(call.isCancelled()).isFalse();
  }

  /** verifyFile fails in its hashing stage, a future of its own, before any request. */
  @Test
  void a_cancel_while_verify_file_fires_its_io_error_loses_to_it(
      WireMockRuntimeInfo wm, @TempDir Path tmp) throws InterruptedException {
    BlockingOnError hook = new BlockingOnError();
    CompletableFuture<?> call = hook.client(wm).documentsAsync().verifyFile(tmp.resolve("missing"));
    assertThat(hook.inHook.await(5, TimeUnit.SECONDS)).as("the io_error fires onError").isTrue();

    assertThat(call.cancel(true)).as("the io_error already settling wins").isFalse();
    hook.release.countDown();

    assertThatThrownBy(call::join)
        .cause()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR));
    assertThat(hook.errors)
        .as("onError fired once, with the io_error")
        .singleElement()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR));
    assertThat(call.isCancelled()).isFalse();
  }

  /** An onError that records the error, then blocks until released, so a test cancels during it. */
  private static final class BlockingOnError {
    final List<Throwable> errors = new CopyOnWriteArrayList<>();
    final CountDownLatch inHook = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);

    PoliPageClient client(WireMockRuntimeInfo wm) {
      return PoliPageClient.builder()
          .apiKey("pp_sandbox_x")
          .baseUrl(URI.create(wm.getHttpBaseUrl()))
          .maxRetries(0)
          .onError(
              e -> {
                errors.add(e);
                inHook.countDown();
                try {
                  release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                  Thread.currentThread().interrupt();
                }
              })
          .build();
    }
  }
}
