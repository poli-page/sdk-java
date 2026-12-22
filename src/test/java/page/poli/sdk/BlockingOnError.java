package page.poli.sdk;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** An onError that records the error, then blocks until released, so a test cancels during it. */
final class BlockingOnError implements Consumer<Throwable> {
  final List<Throwable> errors = new CopyOnWriteArrayList<>();
  final CountDownLatch inHook = new CountDownLatch(1);
  final CountDownLatch release = new CountDownLatch(1);

  @Override
  public void accept(Throwable e) {
    errors.add(e);
    inHook.countDown();
    try {
      release.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
