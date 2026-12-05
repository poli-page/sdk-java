package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * A document whose PDF has the hash given to {@code documents().verify(...)}.
 *
 * @param documentId document id
 * @param projectSlug project slug, or {@code null} once unknown
 * @param templateSlug template slug, or {@code null} once unknown
 * @param environment name of the environment the document was rendered in; an open set
 * @param createdAt render time, ISO 8601
 * @param state {@code "available"}, {@code "deleted"} or {@code "expired"} today; an open set, the
 *     SDK returns whatever the API sends
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IntegrityMatch(
    @JsonProperty("documentId") String documentId,
    @JsonProperty("projectSlug") @Nullable String projectSlug,
    @JsonProperty("templateSlug") @Nullable String templateSlug,
    @JsonProperty("environment") String environment,
    @JsonProperty("createdAt") String createdAt,
    @JsonProperty("state") String state) {}
