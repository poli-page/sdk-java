package page.poli.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.internal.Hooks;

class IntegrityTest {

  @Test
  void a_cancellation_that_turns_true_stops_the_read_early(@TempDir Path tmp) throws IOException {
    Path file = tmp.resolve("big.bin");
    Files.write(file, new byte[300_000]); // five 64 KiB chunks
    AtomicInteger polls = new AtomicInteger();

    assertThatThrownBy(() -> Integrity.sha256(file, () -> polls.incrementAndGet() > 2))
        .isInstanceOf(InterruptedIOException.class);

    // Polled before each chunk: two chunks read, the third poll stopped it. A full read polls 5
    // times.
    assertThat(polls).hasValue(3);
  }

  @Test
  void a_cancellation_that_stays_false_hashes_the_whole_file(@TempDir Path tmp) throws Exception {
    Path file = tmp.resolve("big.bin");
    Files.write(file, new byte[300_000]);
    AtomicInteger polls = new AtomicInteger();

    String hash =
        Integrity.sha256(
            file,
            () -> {
              polls.incrementAndGet();
              return false;
            });

    assertThat(hash).isEqualTo(Integrity.sha256(new byte[300_000]));
    assertThat(polls.get()).isGreaterThanOrEqualTo(5);
  }

  /**
   * The hash stage claims itself before its io_error fires onError: a cancel of the stage landing
   * during that hook loses, and the stage completes with the io_error.
   */
  @Test
  void the_hash_stage_claims_itself_before_its_io_error_fires_on_error(@TempDir Path tmp)
      throws InterruptedException {
    List<Throwable> errors = new CopyOnWriteArrayList<>();
    CountDownLatch inHook = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Hooks hooks =
        new Hooks(
            null,
            null,
            null,
            e -> {
              errors.add(e);
              inHook.countDown();
              try {
                release.await(5, TimeUnit.SECONDS);
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              }
            });
    Calls calls = new Calls(null, null, null, null, hooks);

    CompletableFuture<String> stage = Integrity.sha256Async(calls, tmp.resolve("missing"));
    assertThat(inHook.await(5, TimeUnit.SECONDS)).as("the io_error fires onError").isTrue();

    assertThat(stage.isDone()).as("still settling while onError runs").isFalse();
    assertThat(stage.cancel(true)).as("the claimed stage refuses the cancel").isFalse();
    release.countDown();

    assertThatThrownBy(stage::join)
        .cause()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR));
    assertThat(stage.isCancelled()).isFalse();
    assertThat(errors)
        .singleElement()
        .isInstanceOfSatisfying(
            PoliPageException.class,
            e -> assertThat(e.code()).isEqualTo(PoliPageErrorCode.IO_ERROR));
  }
}
