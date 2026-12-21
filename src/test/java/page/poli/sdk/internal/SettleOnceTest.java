package page.poli.sdk.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SettleOnceTest {

  private static Stream<Arguments> settlers() {
    return Stream.of(
        Arguments.of("complete", (Predicate<SettleOnce<String>>) f -> f.complete("value")),
        Arguments.of(
            "completeExceptionally",
            (Predicate<SettleOnce<String>>)
                f -> f.completeExceptionally(new IllegalStateException())),
        Arguments.of("cancel", (Predicate<SettleOnce<String>>) f -> f.cancel(true)));
  }

  @ParameterizedTest(name = "{0} loses to an earlier claim")
  @MethodSource("settlers")
  void a_claim_wins_over_a_later_settle(String name, Predicate<SettleOnce<String>> settle) {
    SettleOnce<String> future = new SettleOnce<>();
    IllegalStateException error = new IllegalStateException("claimed");

    assertThat(future.claim()).isTrue();
    assertThat(settle.test(future)).isFalse();
    future.completeClaimed(error);

    assertThatThrownBy(future::join).hasCause(error);
  }

  @ParameterizedTest(name = "{0} wins over a later failReported")
  @MethodSource("settlers")
  void a_lost_failReported_does_not_report(String name, Predicate<SettleOnce<String>> settle) {
    SettleOnce<String> future = new SettleOnce<>();
    List<String> reports = new CopyOnWriteArrayList<>();

    assertThat(settle.test(future)).isTrue();
    future.failReported(new IllegalStateException(), () -> reports.add("reported"));

    assertThat(reports).isEmpty();
  }

  @Test
  void failReported_reports_before_the_future_completes() {
    SettleOnce<String> future = new SettleOnce<>();
    IllegalStateException error = new IllegalStateException("failed");
    List<Boolean> doneWhenReported = new CopyOnWriteArrayList<>();

    future.failReported(error, () -> doneWhenReported.add(future.isDone()));

    assertThat(doneWhenReported).containsExactly(false);
    assertThatThrownBy(future::join).hasCause(error);
  }
}
