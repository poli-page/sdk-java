package page.poli.sdk.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import page.poli.sdk.PoliPageErrorCode;
import page.poli.sdk.exception.PoliPageException;

class CallFutureTest {

  /** A stage whose value is already on its way: cancelling it does not stop it. */
  private static final class InTransit<T> extends CompletableFuture<T> {
    @Override
    public boolean cancel(boolean mayInterruptIfRunning) {
      return false;
    }
  }

  /**
   * The abort fires onError before its future completes. A value the stage delivers meanwhile
   * belongs to an aborted call: the step must not run on it, and the value is closed.
   */
  @Test
  void a_value_arriving_while_the_abort_fires_on_error_is_discarded_not_mapped() {
    InTransit<AutoCloseable> upstream = new InTransit<>();
    AtomicBoolean closed = new AtomicBoolean();
    AtomicBoolean stepRan = new AtomicBoolean();
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    List<Boolean> abortedInHook = new CopyOnWriteArrayList<>();
    AtomicReference<CallFuture<String>> call = new AtomicReference<>();
    Hooks hooks =
        new Hooks(
            null,
            null,
            null,
            e -> {
              errors.add(e);
              abortedInHook.add(call.get().isAborted());
              upstream.complete(() -> closed.set(true));
            });
    call.set(
        new Futures(hooks)
            .map(
                upstream,
                (AutoCloseable value, CallFuture<String> c) -> {
                  stepRan.set(true);
                  return "mapped";
                }));

    assertThat(call.get().cancel(true)).isTrue();

    assertThat(abortedInHook).containsExactly(true);
    assertThat(stepRan).isFalse();
    assertThat(closed).isTrue();
    assertThat(call.get().isCancelled()).isTrue();
    assertThat(call.get().isAborted()).isTrue();
    assertThat(errors)
        .singleElement()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.ABORTED));
  }

  @Test
  void a_call_that_completed_is_not_aborted() {
    CallFuture<String> call = new CallFuture<>(Hooks.NONE);

    assertThat(call.complete("done")).isTrue();
    assertThat(call.cancel(true)).isFalse();
    assertThat(call.isAborted()).isFalse();
  }

  /**
   * A failure claimed below a nested call (its onError running) wins over a cancel of the outer
   * call: no second onError, and the call completes with that failure.
   */
  @Test
  void a_cancel_loses_to_a_failure_settling_below_a_nested_call() {
    SettleOnce<String> attempt = new SettleOnce<>();
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    Futures futures = new Futures(new Hooks(null, null, null, errors::add));
    CallFuture<String> call = futures.map(futures.map(attempt, v -> v), v -> v);
    RuntimeException failure = new RuntimeException("404");
    assertThat(attempt.claim()).isTrue();

    assertThat(call.cancel(true)).isFalse();
    attempt.completeClaimed(failure);

    assertThat(errors).isEmpty();
    assertThat(call.isCancelled()).isFalse();
    assertThatThrownBy(call::join).cause().isSameAs(failure);
  }

  @Test
  void a_cancel_of_a_nested_call_cancels_the_attempt_and_fires_on_error_once() {
    SettleOnce<String> attempt = new SettleOnce<>();
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    Futures futures = new Futures(new Hooks(null, null, null, errors::add));
    CallFuture<String> inner = futures.map(attempt, v -> v);
    CallFuture<String> call = futures.map(inner, v -> v);

    assertThat(call.cancel(true)).isTrue();

    assertThat(attempt.isCancelled()).isTrue();
    assertThat(inner.isCancelled()).isTrue();
    assertThat(call.isCancelled()).isTrue();
    assertThat(attempt.complete("late")).isFalse();
    assertThat(errors)
        .singleElement()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.ABORTED));
  }

  /**
   * A map step that fails reports through onError before it throws. A cancel that lands while that
   * onError runs loses to the step's failure, as it does to a failure settling below.
   */
  @Test
  void a_cancel_while_a_failing_step_fires_on_error_loses_to_that_failure() {
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    List<Boolean> cancelledInHook = new CopyOnWriteArrayList<>();
    AtomicReference<CallFuture<String>> call = new AtomicReference<>();
    Hooks hooks =
        new Hooks(
            null,
            null,
            null,
            e -> {
              errors.add(e);
              cancelledInHook.add(call.get().cancel(true));
            });
    CompletableFuture<String> upstream = new CompletableFuture<>();
    RuntimeException failure = new RuntimeException("not JSON");
    call.set(
        new Futures(hooks)
            .map(
                upstream,
                value -> {
                  hooks.error(failure);
                  throw failure;
                }));

    upstream.complete("body");

    assertThat(cancelledInHook).containsExactly(false);
    assertThat(errors).containsExactly(failure);
    assertThat(call.get().isCancelled()).isFalse();
    assertThatThrownBy(call.get()::join).cause().isSameAs(failure);
  }

  /**
   * A stage that already failed holds the call's outcome on its way up, its onError fired: a cancel
   * in that window loses to it.
   */
  @Test
  void a_cancel_loses_to_a_stage_that_already_failed() {
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    CallFuture<String> call = new CallFuture<>(new Hooks(null, null, null, errors::add));
    call.stage(CompletableFuture.failedFuture(new RuntimeException("404")));

    assertThat(call.cancel(true)).isFalse();

    assertThat(errors).isEmpty();
    assertThat(call.isAborted()).isFalse();
  }
}
