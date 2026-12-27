package page.poli.sdk.release;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Prints, one per line, each public symbol of a released SDK jar (the argument) that this JVM's
 * classpath no longer has: a class, or a constructor, a method or a field of one, inherited ones
 * included. A changed parameter or result type removes the old symbol. {@code page.poli.sdk
 * .internal} is not exported, so not public.
 *
 * <p>{@code scripts/check-contract-version.sh} runs it as a single-file program, so it uses no
 * other class of the tests.
 */
final class RemovedSymbols {

  private RemovedSymbols() {}

  public static void main(String[] args) throws Exception {
    Path released = Path.of(args[0]);
    List<URL> current = new ArrayList<>();
    for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
      current.add(Path.of(entry).toUri().toURL());
    }
    // The released classes first: the current classpath then only gives them their dependencies.
    List<URL> before = new ArrayList<>(List.of(released.toUri().toURL()));
    before.addAll(current);

    ClassLoader platform = ClassLoader.getPlatformClassLoader();
    try (JarFile jar = new JarFile(released.toFile());
        URLClassLoader old = new URLClassLoader(before.toArray(URL[]::new), platform);
        URLClassLoader now = new URLClassLoader(current.toArray(URL[]::new), platform)) {
      Set<String> removed = new TreeSet<>();
      for (String name : classNames(jar)) {
        Class<?> then = publicClass(name, old);
        if (then == null) {
          continue;
        }
        Class<?> today = publicClass(name, now);
        if (today == null) {
          removed.add(name.replace('$', '.'));
          continue;
        }
        Set<String> symbols = symbols(then);
        symbols.removeAll(symbols(today));
        removed.addAll(symbols);
      }
      removed.forEach(System.out::println);
    }
  }

  private static List<String> classNames(JarFile jar) {
    return jar.stream()
        .map(entry -> entry.getName())
        .filter(path -> path.endsWith(".class") && !path.endsWith("-info.class"))
        .filter(path -> !path.startsWith("page/poli/sdk/internal/"))
        .map(path -> path.substring(0, path.length() - ".class".length()).replace('/', '.'))
        .toList();
  }

  /** The class, or {@code null} when it is gone or a caller cannot name it. */
  private static @Nullable Class<?> publicClass(String name, ClassLoader loader) {
    try {
      Class<?> found = Class.forName(name, false, loader);
      for (Class<?> each = found; each != null; each = each.getEnclosingClass()) {
        if (!Modifier.isPublic(each.getModifiers())
            || each.isAnonymousClass()
            || each.isLocalClass()) {
          return null;
        }
      }
      return found;
    } catch (ClassNotFoundException e) {
      return null;
    }
  }

  private static Set<String> symbols(Class<?> type) {
    String owner = type.getName().replace('$', '.');
    Set<String> symbols = new TreeSet<>();
    for (Constructor<?> constructor : type.getConstructors()) {
      symbols.add(owner + "#<init>(" + types(constructor.getParameterTypes()) + ")");
    }
    for (Method method : type.getMethods()) {
      symbols.add(
          owner
              + "#"
              + method.getName()
              + "("
              + types(method.getParameterTypes())
              + ") "
              + method.getReturnType().getTypeName());
    }
    for (var field : type.getFields()) {
      symbols.add(owner + "#" + field.getName() + " " + field.getType().getTypeName());
    }
    return symbols;
  }

  private static String types(Class<?>[] types) {
    return Arrays.stream(types).map(Class::getTypeName).collect(Collectors.joining(", "));
  }
}
