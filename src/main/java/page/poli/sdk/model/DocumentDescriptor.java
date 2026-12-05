package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Wire-shape representation of a stored document. Returned by {@code POST /v1/render} (via {@link
 * page.poli.sdk.Render#document}) and {@code GET /v1/documents/{id}} (via {@code
 * client.documents().get(...)} in Phase 6).
 *
 * <p>Top-level fields are system-controlled; {@link #metadata} echoes the caller-supplied bag. Use
 * {@link #presignedPdfUrl()} to fetch the rendered PDF bytes (the URL has a short TTL — get a fresh
 * one by calling {@code documents().get(id)} when {@link #expiresAt} is past).
 *
 * <p>{@link #environment} is the name of the environment the rendering key belongs to ({@code
 * "sandbox"}, {@code "live"}, {@code "staging"}, …). It is an open set: the SDK returns whatever
 * the API sends, unchanged.
 *
 * <p>{@link #sha256} is the SHA-256 of the PDF, 64 lowercase hex characters. It is {@code null}
 * when the API does not send it (an API older than 0.19) or has no hash for the document.
 *
 * <p>The matching shape on the Node SDK is {@code RawDocumentDescriptor}; the deployed API is the
 * source of truth when the two disagree.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DocumentDescriptor(
    @JsonProperty("documentId") String documentId,
    @JsonProperty("organizationId") String organizationId,
    @JsonProperty("projectId") @Nullable String projectId,
    @JsonProperty("projectSlug") @Nullable String projectSlug,
    @JsonProperty("templateId") @Nullable String templateId,
    @JsonProperty("templateSlug") @Nullable String templateSlug,
    @JsonProperty("environment") String environment,
    @JsonProperty("apiKeyId") @Nullable String apiKeyId,
    @JsonProperty("format") String format,
    @JsonProperty("orientation") @Nullable String orientation,
    @JsonProperty("locale") @Nullable String locale,
    @JsonProperty("pageCount") int pageCount,
    @JsonProperty("sizeBytes") long sizeBytes,
    @JsonProperty("sha256") @Nullable String sha256,
    @JsonProperty("createdAt") String createdAt,
    @JsonProperty("metadata") Map<String, Object> metadata,
    @JsonProperty("presignedPdfUrl") String presignedPdfUrl,
    @JsonProperty("expiresAt") String expiresAt) {

  /**
   * Kept for compatibility with code written before {@code sha256} existed: the same as the
   * canonical constructor with {@code sha256} {@code null}.
   */
  public DocumentDescriptor(
      String documentId,
      String organizationId,
      @Nullable String projectId,
      @Nullable String projectSlug,
      @Nullable String templateId,
      @Nullable String templateSlug,
      String environment,
      @Nullable String apiKeyId,
      String format,
      @Nullable String orientation,
      @Nullable String locale,
      int pageCount,
      long sizeBytes,
      String createdAt,
      Map<String, Object> metadata,
      String presignedPdfUrl,
      String expiresAt) {
    this(
        documentId,
        organizationId,
        projectId,
        projectSlug,
        templateId,
        templateSlug,
        environment,
        apiKeyId,
        format,
        orientation,
        locale,
        pageCount,
        sizeBytes,
        null,
        createdAt,
        metadata,
        presignedPdfUrl,
        expiresAt);
  }
}
