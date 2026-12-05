package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * The document a {@link DocumentProof} is about.
 *
 * @param id document id
 * @param organizationId owning organization
 * @param projectId project id; {@code null} once the project is deleted or moved
 * @param projectSlug project slug, or {@code null}
 * @param templateSlug template slug, or {@code null}
 * @param environment name of the environment the document was rendered in; an open set
 * @param createdAt render time, ISO 8601
 * @param pageCount number of pages
 * @param sizeBytes PDF size in bytes
 * @param format page format used
 * @param state {@code "available"}, {@code "deleted"} or {@code "expired"} today; an open set, the
 *     SDK returns whatever the API sends
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DocumentProofDocument(
    @JsonProperty("id") String id,
    @JsonProperty("organizationId") String organizationId,
    @JsonProperty("projectId") @Nullable String projectId,
    @JsonProperty("projectSlug") @Nullable String projectSlug,
    @JsonProperty("templateSlug") @Nullable String templateSlug,
    @JsonProperty("environment") String environment,
    @JsonProperty("createdAt") String createdAt,
    @JsonProperty("pageCount") int pageCount,
    @JsonProperty("sizeBytes") long sizeBytes,
    @JsonProperty("format") String format,
    @JsonProperty("state") String state) {}
