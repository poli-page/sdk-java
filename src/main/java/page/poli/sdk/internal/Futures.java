package page.poli.sdk.internal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Builds the {@link CallFuture}s the async facades return. Cancelling one cancels the stage in
 * flight upstream (an attempt, a retry wait, the download), which {@link
 * CompletableFuture#thenApply} and {@link CompletableFuture#thenCompose} do not do. A value that
 * arrives after the call was cancelled is closed when it is closeable (a PDF stream), so no
 * connection leaks. Errors reach the returned future unwrapped, so {@code join()} throws {@code
 * CompletionException(PoliPageException)}.
 */
public final class Futures {

  private final Hooks hooks;

  /**
   * @param hooks the client's hooks; {@code onError} fires when a call is cancelled
   */
  public Futures(Hooks hooks) {
    this.hooks = hooks;
  }

  /**
   * @param upstream the stage in flight
   * @param fn maps its value; a thrown exception fails the returned future
   * @param <T> upstream value type
   * @param <R> result type
   * @return a future of {@code fn(value)}; cancelling it cancels {@code upstream}
   */
  public <T, R> CallFuture<R> map(
      CompletableFuture<T> upstream, Function<? super T, ? extends R> fn) {
    return map(upstream, (value, call) -> fn.apply(value));
  }

  /**
   * Like {@link #map(CompletableFuture, Function)}, for a step that takes long once the value is
   * there (copying a PDF stream to a file): {@code fn} gets the call's future too, to register with
   * {@link CallFuture#onAbort(Runnable)} what stops that step, and to see whether the call was
   * aborted meanwhile.
   *
   * @param upstream the stage in flight
   * @param fn maps its value; a thrown exception fails the returned future
   * @param <T> upstream value type
   * @param <R> result type
   * @return a future of {@code fn(value, call)}; cancelling it cancels {@code upstream}
   */
  public <T, R> CallFuture<R> map(
      CompletableFuture<T> upstream, BiFunction<? super T, CallFuture<R>, ? extends R> fn) {
    CallFuture<R> result = new CallFuture<>(hooks);
    result.stage(upstream);
    upstream.whenComplete(
        (value, error) -> {
          if (error != null) {
            result.completeExceptionally(RetryLoop.unwrap(error));
          } else if (result.isAborted()) {
            discard(value);
          } else {
            // Also when the caller completed the future itself (complete(), orTimeout()): that is
            // not an abort, so the step runs, and a value nobody can receive is then closed.
            deliver(result, value, fn);
          }
        });
    return result;
  }

  /**
   * @param upstream the first stage
   * @param fn starts the second stage from the first one's value
   * @param <T> first value type
   * @param <R> result type
   * @return a future of the second stage's value; cancelling it cancels the stage in flight
   */
  public <T, R> CallFuture<R> compose(
      CompletableFuture<T> upstream, Function<? super T, CompletableFuture<R>> fn) {
    CallFuture<R> result = new CallFuture<>(hooks);
    result.stage(upstream);
    upstream.whenComplete(
        (value, error) -> {
          if (error != null) {
            result.completeExceptionally(RetryLoop.unwrap(error));
            return;
          }
          if (result.isDone() || result.isAborted()) {
            discard(value);
            return;
          }
          CompletableFuture<R> next;
          try {
            next = result.runStep(() -> fn.apply(value));
          } catch (Throwable t) {
            result.failStep(t);
            return;
          }
          result.stage(next);
          next.whenComplete(
              (second, secondError) -> {
                if (secondError != null) {
                  result.failStep(RetryLoop.unwrap(secondError));
                } else if (!result.completeStep(second)) {
                  discard(second);
                }
              });
        });
    return result;
  }

  /**
   * Run {@code work} on {@code executor} as a stage of a call (hashing a file). A failure it
   * reports through {@code onError} claims the stage before the hook fires, so a cancel of the call
   * landing during that {@code onError} loses to the failure: {@code onError} fires once.
   *
   * @param executor runs {@code work}
   * @param work the stage's work; it gets whether the stage was cancelled, to stop early
   * @param <T> the stage's value
   * @return the stage; cancelling it turns the flag {@code work} got to {@code true}
   */
  public static <T> CompletableFuture<T> supplyStep(
      Executor executor, Function<BooleanSupplier, ? extends T> work) {
    SettleOnce<T> stage = new SettleOnce<>();
    boolean[] failing = {false};
    BooleanSupplier claim =
        () -> {
          if (!failing[0] && stage.claim()) {
            failing[0] = true;
          }
          // false: the call was aborted first, and the abort is its one error.
          return failing[0];
        };
    executor.execute(
        () -> {
          T value;
          try {
            value = Hooks.inStep(claim, () -> work.apply(stage::isCancelled));
          } catch (Throwable t) {
            if (failing[0]) {
              stage.completeClaimed(t);
            } else {
              stage.completeExceptionally(t);
            }
            return;
          }
          if (failing[0]) {
            stage.completeClaimedValue(value);
          } else if (!stage.complete(value)) {
            discard(value);
          }
        });
    return stage;
  }

  private static <T, R> void deliver(
      CallFuture<R> result, T value, BiFunction<? super T, CallFuture<R>, ? extends R> fn) {
    R mapped;
    try {
      mapped = result.runStep(() -> fn.apply(value, result));
    } catch (Throwable t) {
      result.failStep(t);
      return;
    }
    if (!result.completeStep(mapped)) {
      discard(mapped);
    }
  }

  /**
   * Close a value nobody will read, such as a PDF stream that arrived after a cancel.
   *
   * @param value the value; only an {@link AutoCloseable} is closed
   */
  public static void discard(@Nullable Object value) {
    if (value instanceof AutoCloseable closeable) {
      try {
        closeable.close();
      } catch (Exception ignored) {
        // nobody reads it
      }
    }
  }
}
