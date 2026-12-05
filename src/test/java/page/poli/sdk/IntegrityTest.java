package page.poli.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
}
