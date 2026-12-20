package page.poli.sdk;

import java.net.http.HttpResponse;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.model.Identity;

/**
 * Blocking facade for the identity of the API key. Obtain via {@link PoliPageClient#auth()}.
 *
 * <p>{@link #whoami()} runs through the SDK's retry policy. Interrupting the calling thread ends
 * the call with {@code aborted}.
 */
public final class Auth {

  private static final String ME_PATH = "/v1/me";

  private final Calls calls;

  Auth(Calls calls) {
    this.calls = calls;
  }

  /**
   * Who the client's API key is: how it authenticates, the key and its organization. A cheap call
   * to check a key before relying on it. The API's {@code user} field is not returned.
   *
   * @return the identity
   * @throws PoliPageException on any non-2xx response after retries ({@code INVALID_API_KEY} and
   *     {@code API_KEY_EXPIRED} among them), a non-JSON 2xx body ({@code invalid_response}), or
   *     transport failure
   */
  public Identity whoami() {
    HttpResponse<byte[]> response = calls.send("GET", ME_PATH);
    return calls.json(response, ME_PATH, Identity.class);
  }
}
