package page.poli.sdk.internal;

/**
 * SDK version embedded in the {@code User-Agent} header: the version of the next release, the same
 * as the {@code pom.xml} {@code <version>} element. Bumped by hand after each release.
 */
public final class Version {

  /** Current SDK version. */
  public static final String VALUE = "0.29.0";

  private Version() {}
}
