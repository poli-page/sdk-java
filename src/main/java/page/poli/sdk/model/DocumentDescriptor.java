package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * <p>{@link #deleteAfter()} is when the document is deleted: empty for a permanent document, or
 * when the API does not send it (an API older than 0.26). The SDK never compares it with its own
 * clock: a document read after it is gone is the API's {@code 410 DOCUMENT_GONE}.
 *
 * <p>{@link #storage} is the document's storage policy ({@code "ephemeral"}, {@code "permanent"},
 * …). It is an open set: the SDK returns whatever the API sends, unchanged, and {@code null} when
 * the API does not send it.
 *
 * <p>{@link #diagnostics} lists what the render did without failing (a clipped element, a missing
 * asset, a dropped font), as sent on the response of {@code POST /v1/render}: an empty list when
 * there is nothing to report, and {@code null} when the API does not send the field, as on {@code
 * GET /v1/documents/{id}}.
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
    @JsonProperty("deleteAfter")
        @JsonSerialize(using = DeleteAfterSerializer.class)
        @JsonDeserialize(using = DeleteAfterDeserializer.class)
        Optional<Instant> deleteAfter,
    @JsonProperty("storage") @Nullable String storage,
    @JsonProperty("presignedPdfUrl") String presignedPdfUrl,
    @JsonProperty("expiresAt") String expiresAt,
    @JsonProperty("diagnostics") @JsonInclude(JsonInclude.Include.NON_NULL)
        @Nullable List<Diagnostic> diagnostics) {

  /** A {@code null} {@code deleteAfter} reads as empty, never as {@code null}. */
  public DocumentDescriptor {
    deleteAfter = deleteAfter == null ? Optional.empty() : deleteAfter;
  }

  /**
   * Kept for compatibility with code written before {@code diagnostics} existed: the same as the
   * canonical constructor with {@code diagnostics} {@code null}.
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
      @Nullable String sha256,
      String createdAt,
      Map<String, Object> metadata,
      Optional<Instant> deleteAfter,
      @Nullable String storage,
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
        sha256,
        createdAt,
        metadata,
        deleteAfter,
        storage,
        presignedPdfUrl,
        expiresAt,
        null);
  }

  /**
   * Kept for compatibility with code written before {@code deleteAfter} and {@code storage}
   * existed: the same as the canonical constructor with an empty {@code deleteAfter} and a {@code
   * null} {@code storage} and {@code diagnostics}.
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
      @Nullable String sha256,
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
        sha256,
        createdAt,
        metadata,
        Optional.empty(),
        null,
        presignedPdfUrl,
        expiresAt);
  }

  /**
   * Kept for compatibility with code written before {@code sha256} existed: the same as the
   * canonical constructor with {@code sha256} {@code null}, an empty {@code deleteAfter} and a
   * {@code null} {@code storage} and {@code diagnostics}.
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
        Optional.empty(),
        null,
        presignedPdfUrl,
        expiresAt);
  }

  // deleteAfter on the wire: an ISO 8601 string or null, read and written with no Jackson
  // module, so the descriptor binds the same with any ObjectMapper.

  /** Writes the instant as its ISO 8601 string, an empty value as {@code null}. */
  private static final class DeleteAfterSerializer extends JsonSerializer<Optional<Instant>> {
    @Override
    public void serialize(Optional<Instant> value, JsonGenerator gen, SerializerProvider provider)
        throws IOException {
      if (value.isPresent()) {
        gen.writeString(value.get().toString());
      } else {
        gen.writeNull();
      }
    }
  }

  /**
   * Reads an ISO 8601 string (with {@code Z} or an offset). A JSON {@code null} or an absent field
   * reaches the compact constructor as {@code null}, which makes it empty.
   */
  private static final class DeleteAfterDeserializer extends JsonDeserializer<Optional<Instant>> {
    @Override
    public Optional<Instant> deserialize(JsonParser p, DeserializationContext ctxt)
        throws IOException {
      if (p.currentToken() != JsonToken.VALUE_STRING) {
        return ctxt.reportInputMismatch(this, "deleteAfter is not a string");
      }
      String text = p.getText();
      try {
        return Optional.of(OffsetDateTime.parse(text).toInstant());
      } catch (DateTimeException e) {
        return ctxt.reportInputMismatch(this, "deleteAfter is not an ISO 8601 date-time: %s", text);
      }
    }
  }
}
