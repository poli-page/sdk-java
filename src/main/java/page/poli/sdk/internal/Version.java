package page.poli.sdk.internal;

/**
 * SDK version embedded in the {@code User-Agent} header: the version of the next release, the same
 * as the {@code pom.xml} {@code <version>} element. Bumped by hand after each release, and with a
 * new API contract minor (see {@code RELEASING.md}).
 */
public final class Version {

  /** Current SDK version. */
  public static final String VALUE = "0.33.0";

  private Version() {}
}
