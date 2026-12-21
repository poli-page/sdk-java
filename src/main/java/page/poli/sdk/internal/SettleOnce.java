package page.poli.sdk.internal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A future settled by one winner: the first {@code complete}, {@code completeExceptionally}, {@code
 * cancel} or {@link #claim()} wins, every later one loses. A claim lets the winner report before it
 * completes the future ({@link #failReported}), so a thread waiting in {@code join()} wakes up with
 * {@code onError} already fired.
 *
 * @param <T> the value
 */
class SettleOnce<T> extends CompletableFuture<T> {

  private final AtomicBoolean claimed = new AtomicBoolean();

  /**
   * @return {@code true} for the one call that settles this future; it must then complete it with
   *     {@link #completeClaimed(Throwable)}
   */
  boolean claim() {
    return claimed.compareAndSet(false, true);
  }

  /** Complete exceptionally after a successful {@link #claim()}. */
  void completeClaimed(Throwable error) {
    super.completeExceptionally(error);
  }

  /** Complete with {@code value} after a successful {@link #claim()}. */
  void completeClaimedValue(T value) {
    super.complete(value);
  }

  /**
   * Fail with {@code error} if no other outcome got there first, running {@code report} (fire
   * {@code onError}) before the future completes.
   */
  void failReported(Throwable error, Runnable report) {
    if (claim()) {
      report.run();
      completeClaimed(error);
    }
  }

  @Override
  public boolean complete(T value) {
    return claim() && super.complete(value);
  }

  @Override
  public boolean completeExceptionally(Throwable error) {
    return claim() && super.completeExceptionally(error);
  }

  @Override
  public boolean cancel(boolean mayInterruptIfRunning) {
    return claim() ? super.cancel(mayInterruptIfRunning) : isCancelled();
  }

  @Override
  public <U> CompletableFuture<U> newIncompleteFuture() {
    return new CompletableFuture<>();
  }
}
