package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Options for {@code client.documents().thumbnails(id, options)}. Construct via {@link #builder()}.
 *
 * <p>Every option is optional: an unset option is not sent and the API applies its default. The SDK
 * does not check bounds; out-of-range values get {@code 400 VALIDATION_ERROR} from the API.
 *
 * <p>Wire-shape envelope: the SDK wraps this object under a {@code "thumbnails"} key when sending —
 * consumers don't see that detail. With no option set, the request body is {@code {}}.
 *
 * @param shortSide short side of each page in pixels, whatever its orientation, 50–2000; {@code
 *     null} uses the API default (400)
 * @param width deprecated name of {@code shortSide}; the API refuses both together
 * @param format output format; {@code null} uses the API default ({@link ThumbnailFormat#JPEG})
 * @param quality image quality 1–100, {@code jpeg} only; {@code null} uses the API default
 * @param pages 1-based page numbers to render; {@code null} renders all pages
 */
@JsonInclude(Include.NON_NULL)
public record ThumbnailOptions(
    @JsonProperty("shortSide") @Nullable Integer shortSide,
    @JsonProperty("width") @Nullable Integer width,
    @JsonProperty("format") @Nullable ThumbnailFormat format,
    @JsonProperty("quality") @Nullable Integer quality,
    @JsonProperty("pages") @Nullable List<Integer> pages) {

  /** Compact constructor: defensive copy of {@code pages}. */
  public ThumbnailOptions {
    if (pages != null) {
      pages = List.copyOf(pages);
    }
  }

  /**
   * The short side of each page under its former name.
   *
   * @return pixels, or {@code null} when not set
   * @deprecated use {@link #shortSide()}; the API refuses both together
   */
  @Deprecated
  @JsonProperty("width")
  public @Nullable Integer width() {
    return width;
  }

  /**
   * Returns a fresh {@link Builder}.
   *
   * @return a new builder with no option set
   */
  public static Builder builder() {
    return new Builder();
  }

  /** Fluent builder for {@link ThumbnailOptions}. */
  public static final class Builder {

    private @Nullable Integer shortSide;
    private @Nullable Integer width;
    private @Nullable ThumbnailFormat format;
    private @Nullable Integer quality;
    private @Nullable List<Integer> pages;

    private Builder() {}

    /**
     * Sets the short side of each page in pixels, whatever its orientation (API range 50–2000,
     * default 400). Optional.
     *
     * @param shortSide pixels, or {@code null} to use the API default
     * @return this builder
     */
    public Builder shortSide(@Nullable Integer shortSide) {
      this.shortSide = shortSide;
      return this;
    }

    /**
     * Sets the short side of each page under its former name.
     *
     * @param width pixels, or {@code null} to use the API default
     * @return this builder
     * @deprecated use {@link #shortSide(Integer)}; the API refuses both together
     */
    @Deprecated
    public Builder width(@Nullable Integer width) {
      this.width = width;
      return this;
    }

    /**
     * Sets the output format (API default {@link ThumbnailFormat#JPEG}). Optional.
     *
     * @param format the format, or {@code null} to use the API default
     * @return this builder
     */
    public Builder format(@Nullable ThumbnailFormat format) {
      this.format = format;
      return this;
    }

    /**
     * Sets the image quality (1–100, {@code jpeg} only). Optional.
     *
     * @param quality 1–100, or {@code null} to use the API default
     * @return this builder
     */
    public Builder quality(@Nullable Integer quality) {
      this.quality = quality;
      return this;
    }

    /**
     * Restricts rendering to the listed 1-based page numbers. Optional.
     *
     * @param pages page numbers, or {@code null} to render all pages
     * @return this builder
     */
    public Builder pages(@Nullable List<Integer> pages) {
      this.pages = pages == null ? null : List.copyOf(pages);
      return this;
    }

    /**
     * Produces an immutable {@link ThumbnailOptions}.
     *
     * @return the options record
     */
    public ThumbnailOptions build() {
      return new ThumbnailOptions(shortSide, width, format, quality, pages);
    }
  }
}
