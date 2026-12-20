package page.poli.sdk;

import java.util.concurrent.CompletableFuture;
import page.poli.sdk.model.Identity;

/**
 * Asynchronous counterpart of {@link Auth}. Obtain via {@link PoliPageClient#authAsync()}.
 *
 * <p>Same method, same wire contract and retry policy as {@link Auth}; the return type becomes
 * {@code CompletableFuture<T>}. Exceptions inside the chain wrap in {@link
 * java.util.concurrent.CompletionException} per JDK convention. Cancelling the returned future
 * aborts the call, as for the other async facades.
 */
public final class AuthAsync {

  private static final String ME_PATH = "/v1/me";

  private final Calls calls;

  AuthAsync(Calls calls) {
    this.calls = calls;
  }

  /** Async variant of {@link Auth#whoami()}. */
  public CompletableFuture<Identity> whoami() {
    return calls
        .futures()
        .map(
            calls.sendAsync("GET", ME_PATH),
            response -> calls.json(response, ME_PATH, Identity.class));
  }
}
