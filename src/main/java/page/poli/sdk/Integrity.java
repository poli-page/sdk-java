package page.poli.sdk;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.channels.ClosedByInterruptException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import page.poli.sdk.exception.PoliPageException;

/**
 * Local SHA-256 hashing for {@code verifyBytes} and {@code verifyFile}: nothing here sends a
 * request, and the file is never uploaded.
 */
final class Integrity {

  private static final int CHUNK_SIZE = 64 * 1024;

  /** Threads that hash files for the async facade; daemons that end after a minute idle. */
  private static final Executor HASHING =
      Executors.newCachedThreadPool(
          task -> {
            Thread thread = new Thread(task, "poli-page-hash");
            thread.setDaemon(true);
            return thread;
          });

  private Integrity() {}

  /** The request body of {@code POST /v1/integrity/verify}. */
  static Map<String, String> verifyBody(String sha256) {
    return Map.of("sha256", sha256);
  }

  /** SHA-256 of exactly the bytes of {@code bytes}, as 64 lowercase hex characters. */
  static String sha256(byte[] bytes) {
    return HexFormat.of().formatHex(digest().digest(bytes));
  }

  /**
   * SHA-256 of the file at {@code path}, read as a stream in chunks, never whole into memory.
   *
   * <p>The path's attributes are read first (following symbolic links): anything that is not a
   * regular file (a directory, a FIFO, a device, a socket) is refused before it is opened, since
   * opening a FIFO would block. The file is not re-checked after that: a file swapped for a FIFO in
   * between is outside what this guards.
   *
   * @param cancelled polled before each chunk; when it is true the read stops with an {@link
   *     InterruptedIOException}
   * @throws IOException when the file is missing, not a regular file, unreadable, or the read was
   *     cancelled or interrupted
   */
  static String sha256(Path path, BooleanSupplier cancelled) throws IOException {
    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
    if (!attributes.isRegularFile()) {
      throw new FileSystemException(path.toString(), null, "not a regular file");
    }
    MessageDigest digest = digest();
    try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
      byte[] buffer = new byte[CHUNK_SIZE];
      int read;
      do {
        if (cancelled.getAsBoolean()) {
          throw new InterruptedIOException("cancelled");
        }
        read = in.read(buffer);
      } while (read != -1);
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  /**
   * {@link #sha256(Path, BooleanSupplier)} with the SDK's errors: an unreadable file is {@code
   * io_error}; an interrupt of the calling thread (the flag set at entry or during the read) is
   * {@code aborted}, with the flag left set. Every error fires {@code onError} once.
   */
  static String sha256OrThrow(Calls calls, Path path) {
    return sha256OrThrow(calls, path, () -> false);
  }

  private static String sha256OrThrow(Calls calls, Path path, BooleanSupplier callCancelled) {
    BooleanSupplier cancelled =
        () -> callCancelled.getAsBoolean() || Thread.currentThread().isInterrupted();
    try {
      return sha256(path, cancelled);
    } catch (IOException e) {
      boolean interrupted =
          e instanceof InterruptedIOException || e instanceof ClosedByInterruptException;
      if (callCancelled.getAsBoolean()) {
        // The async call was cancelled: its future already reported aborted once.
        throw aborted(e);
      }
      if (interrupted || Thread.currentThread().isInterrupted()) {
        Thread.currentThread().interrupt();
        throw calls.failed(aborted(e));
      }
      throw calls.failed(PoliPageClient.readError(path, e));
    }
  }

  private static PoliPageException aborted(Throwable cause) {
    return new PoliPageException(PoliPageErrorCode.ABORTED, 0, "Request was aborted", null, cause);
  }

  /**
   * The hash of {@code path} off the calling thread, so an async call never blocks its caller on
   * disk. A failure completes the future with the {@code io_error}. Cancelling the future stops the
   * read at the next chunk.
   */
  static CompletableFuture<String> sha256Async(Calls calls, Path path) {
    CompletableFuture<String> hash = new CompletableFuture<>();
    HASHING.execute(
        () -> {
          try {
            hash.complete(sha256OrThrow(calls, path, hash::isCancelled));
          } catch (Throwable t) {
            hash.completeExceptionally(t);
          }
        });
    return hash;
  }

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      // SHA-256 is required of every Java platform implementation.
      throw new IllegalStateException("SHA-256 is not available", e);
    }
  }
}
