package page.poli.sdk.internal;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import page.poli.sdk.RequestEvent;
import page.poli.sdk.ResponseEvent;
import page.poli.sdk.RetryEvent;

/**
 * The client's observability hooks. Each one is optional, and a hook that throws never breaks the
 * request: its error is swallowed.
 *
 * @param onRequest before each attempt
 * @param onResponse after each 2xx answer, once its body is read
 * @param onRetry before each wait between attempts
 * @param onError once, with the error a call is about to throw
 */
public record Hooks(
    @Nullable Consumer<RequestEvent> onRequest,
    @Nullable Consumer<ResponseEvent> onResponse,
    @Nullable Consumer<RetryEvent> onRetry,
    @Nullable Consumer<Throwable> onError) {

  /** No hook at all. */
  public static final Hooks NONE = new Hooks(null, null, null, null);

  void request(RequestEvent event) {
    fire(onRequest, event);
  }

  void response(ResponseEvent event) {
    fire(onResponse, event);
  }

  void retry(RetryEvent event) {
    fire(onRetry, event);
  }

  /**
   * Fire {@code onError}.
   *
   * @param error the error a call is about to end with
   */
  public void error(Throwable error) {
    BooleanSupplier claim = STEP_CLAIM.get();
    if (claim == null) {
      fire(onError, error);
      return;
    }
    if (!claim.getAsBoolean()) {
      // The call was aborted first: the abort is its one error.
      return;
    }
    // The hook is the user's code, not the step's: it reports nothing for this call.
    STEP_CLAIM.remove();
    try {
      fire(onError, error);
    } finally {
      STEP_CLAIM.set(claim);
    }
  }

  /** What an {@code onError} fired by the step running on this thread claims first. */
  private static final ThreadLocal<@Nullable BooleanSupplier> STEP_CLAIM = new ThreadLocal<>();

  /**
   * Run a call's step (parsing a body, copying a PDF) so that a failure it reports claims the call
   * before {@code onError} fires: an abort landing during that {@code onError} then loses to it.
   *
   * @param claim claims the call for the step's failure; {@code false} when the call was aborted,
   *     and {@code onError} then stays quiet
   */
  static <R> R inStep(BooleanSupplier claim, Supplier<R> step) {
    BooleanSupplier outer = STEP_CLAIM.get();
    STEP_CLAIM.set(claim);
    try {
      return step.get();
    } finally {
      if (outer == null) {
        STEP_CLAIM.remove();
      } else {
        STEP_CLAIM.set(outer);
      }
    }
  }

  private static <T> void fire(@Nullable Consumer<T> hook, T event) {
    if (hook == null) {
      return;
    }
    try {
      hook.accept(event);
    } catch (Throwable ignored) {
      // A faulty hook never breaks the request.
    }
  }
}
