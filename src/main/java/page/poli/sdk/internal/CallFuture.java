package page.poli.sdk.internal;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import page.poli.sdk.PoliPageErrorCode;
import page.poli.sdk.exception.PoliPageException;

/**
 * The future an async SDK call returns. {@link #cancel(boolean)} aborts the call: it cancels the
 * work in flight (an attempt, a retry wait, the download), fires {@code onError} once with the
 * SDK's {@code aborted} error, and completes this future with a {@link CancellationException} whose
 * {@linkplain CancellationException#getCause() cause} is that error. The {@code Future} contract
 * holds: {@link #isCancelled()} is {@code true} and {@code get()} / {@code join()} throw that
 * {@code CancellationException}, the same one on every JDK. A cancel that lands while the call's
 * own failure is already being reported (its {@code onError} running) returns {@code false}: this
 * future then completes with that failure, and {@code onError} fires once.
 *
 * <p>Stages chained on it ({@code thenApply}…) are plain {@code CompletableFuture}s.
 *
 * @param <T> the call's value
 */
public final class CallFuture<T> extends SettleOnce<T> {

  private static final Runnable NOTHING = () -> {};

  private final Hooks hooks;
  private final List<Runnable> onAbort = new CopyOnWriteArrayList<>();
  private volatile @Nullable CompletableFuture<?> stage;
  private volatile boolean aborting;
  private volatile boolean failing;

  CallFuture(Hooks hooks) {
    this.hooks = hooks;
  }

  /**
   * Register what stops the work in flight when the call is aborted. It runs at once if the call
   * was already aborted.
   *
   * @param action cancels a stage, closes a stream…
   */
  public void onAbort(Runnable action) {
    onAbort.add(action);
    if (aborting) {
      action.run();
    }
  }

  /**
   * Make {@code next} the stage in flight, the one an abort cancels (a call has one at a time). An
   * outcome that stage is already settling (a failure firing its {@code onError}) wins over the
   * abort. It is cancelled at once if the call was already aborted.
   */
  void stage(CompletableFuture<?> next) {
    stage = next;
    if (aborting) {
      stop(next);
    }
  }

  /**
   * Whether the call is aborted, from the moment the abort wins: unlike {@link #isCancelled()}, it
   * is already {@code true} while the abort stops the work and fires {@code onError}, before this
   * future completes. A step stopped by the abort checks it, so it does not report its own failure
   * next to the {@code aborted} one.
   *
   * @return {@code true} once the call is aborted
   */
  public boolean isAborted() {
    return aborting || isCancelled();
  }

  /**
   * Run this call's step; a failure it reports through {@code onError} claims the call first (see
   * {@link Hooks#inStep}).
   */
  <R> R runStep(Supplier<R> step) {
    return Hooks.inStep(this::claimForStepFailure, step);
  }

  /**
   * @return {@code false} when the call was aborted, so the step's failure is not reported
   */
  private boolean claimForStepFailure() {
    if (failing) {
      return true;
    }
    if (claim()) {
      failing = true;
      return true;
    }
    // Completed by hand (complete(), orTimeout()): not an abort, the failure is still reported.
    return !isAborted();
  }

  /** Fail with the step's error; the call may be claimed by it already. */
  void failStep(Throwable error) {
    if (failing) {
      completeClaimed(error);
    } else {
      completeExceptionally(error);
    }
  }

  /**
   * Complete with the step's value; the call may be claimed by a failure it reported already.
   *
   * @return whether this call took the value
   */
  boolean completeStep(T value) {
    if (failing) {
      completeClaimedValue(value);
      return true;
    }
    return complete(value);
  }

  /**
   * Abort the call. Whatever {@code mayInterruptIfRunning}, the work in flight is cancelled. An
   * outcome already settling below (a failure whose {@code onError} is running) wins: the call then
   * completes with it, and this returns {@code false}.
   *
   * @param mayInterruptIfRunning ignored
   * @return {@code true} if the call is aborted: by this call, or by an earlier one
   */
  @Override
  public boolean cancel(boolean mayInterruptIfRunning) {
    return abort(true);
  }

  /** Abort as part of an enclosing call, which reports the {@code aborted} error itself. */
  void abortQuietly() {
    abort(false);
  }

  private boolean abort(boolean report) {
    Runnable below = claimForAbort();
    if (below == null) {
      // Another cancel, or the call's own outcome, got there first: nothing more to report.
      return isAborted();
    }
    finishAbort(below, report);
    return true;
  }

  /**
   * Claim the stage in flight below this call, then this call, for an abort. Deepest first, so an
   * outcome already settling below keeps its claim and the abort leaves everything as it was.
   *
   * @return what completes the claimed stage below as cancelled, or {@code null} when an outcome
   *     got there first
   */
  private @Nullable Runnable claimForAbort() {
    Runnable below = claimBelow(stage);
    if (below == null) {
      return null;
    }
    if (!claim()) {
      // Completed by hand meanwhile: nobody reads the stage below any more.
      below.run();
      return null;
    }
    aborting = true;
    return below;
  }

  private static @Nullable Runnable claimBelow(@Nullable CompletableFuture<?> below) {
    if (below == null) {
      return NOTHING;
    }
    if (below.isDone()) {
      // A failure done below is on its way to this call, already reported: it wins.
      return below.isCompletedExceptionally() ? null : NOTHING;
    }
    if (below instanceof CallFuture<?> call) {
      Runnable deeper = call.claimForAbort();
      return deeper == null ? null : () -> call.finishAbort(deeper, false);
    }
    if (below instanceof SettleOnce<?> settle) {
      if (settle.claim()) {
        return () -> settle.completeClaimed(new CancellationException("Request was aborted"));
      }
      // Claimed and not done: it is settling with its own outcome, which wins.
      return settle.isDone() ? NOTHING : null;
    }
    return () -> below.cancel(true);
  }

  /** Stop the work and fire onError before completing, so join() wakes up with both done. */
  private void finishAbort(Runnable below, boolean report) {
    PoliPageException aborted =
        new PoliPageException(PoliPageErrorCode.ABORTED, 0, "Request was aborted", null, null);
    CancellationException cancelled = new CancellationException("Request was aborted");
    cancelled.initCause(aborted);
    try {
      below.run();
      CompletableFuture<?> current = stage;
      if (current != null) {
        // A stage that started while the abort claimed this call.
        stop(current);
      }
      for (Runnable action : onAbort) {
        action.run();
      }
      if (report) {
        hooks.error(aborted);
      }
    } finally {
      completeClaimed(cancelled);
    }
  }

  /** Cancel a stage of an aborted call; a nested call's own future does not report it again. */
  private static void stop(CompletableFuture<?> stage) {
    if (stage instanceof CallFuture<?> call) {
      call.abortQuietly();
    } else {
      stage.cancel(true);
    }
  }

  // Later JDKs throw a new CancellationException from join() / get(), with the one this future
  // completed with as its cause. Throw that one, so getCause() is the aborted error on every JDK.

  @Override
  public T join() {
    try {
      return super.join();
    } catch (CancellationException e) {
      throw own(e);
    }
  }

  @Override
  public T get() throws InterruptedException, ExecutionException {
    try {
      return super.get();
    } catch (CancellationException e) {
      throw own(e);
    }
  }

  @Override
  public T get(long timeout, TimeUnit unit)
      throws InterruptedException, ExecutionException, TimeoutException {
    try {
      return super.get(timeout, unit);
    } catch (CancellationException e) {
      throw own(e);
    }
  }

  @Override
  public T getNow(T valueIfAbsent) {
    try {
      return super.getNow(valueIfAbsent);
    } catch (CancellationException e) {
      throw own(e);
    }
  }

  /** The exception this future completed with, unwrapped from the JDK's own if it wraps it. */
  private static CancellationException own(CancellationException thrown) {
    if (thrown.getCause() instanceof CancellationException completedWith
        && completedWith.getCause() instanceof PoliPageException) {
      return completedWith;
    }
    return thrown;
  }

  @Override
  public <U> CompletableFuture<U> newIncompleteFuture() {
    return new CompletableFuture<>();
  }
}
