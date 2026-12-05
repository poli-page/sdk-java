package page.poli.sdk;

import java.io.IOException;
import java.io.InputStream;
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
   * @throws IOException when the file is missing, not a regular file, or unreadable
   */
  static String sha256(Path path) throws IOException {
    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
    if (!attributes.isRegularFile()) {
      throw new FileSystemException(path.toString(), null, "not a regular file");
    }
    MessageDigest digest = digest();
    try (InputStream in = new DigestInputStream(Files.newInputStream(path), digest)) {
      byte[] buffer = new byte[CHUNK_SIZE];
      while (in.read(buffer) != -1) {
        // the digest stream hashes what is read; nothing to keep
      }
    }
    return HexFormat.of().formatHex(digest.digest());
  }

  /** {@link #sha256(Path)} with a read failure raised as the SDK's {@code io_error}. */
  static String sha256OrThrow(Calls calls, Path path) {
    try {
      return sha256(path);
    } catch (IOException e) {
      PoliPageException error = PoliPageClient.readError(path, e);
      throw calls.failed(error);
    }
  }

  /**
   * {@link #sha256OrThrow(Calls, Path)} off the calling thread, so an async call never blocks its
   * caller on disk. A failure completes the future with the {@code io_error}.
   */
  static CompletableFuture<String> sha256Async(Calls calls, Path path) {
    return CompletableFuture.supplyAsync(() -> sha256OrThrow(calls, path), HASHING);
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
