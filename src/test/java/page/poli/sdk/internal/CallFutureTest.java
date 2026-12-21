package page.poli.sdk.internal;

import static org.assertj.core.api.Assertions.assertThat;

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
}
