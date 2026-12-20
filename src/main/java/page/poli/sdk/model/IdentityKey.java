package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * The API key that made a request. The secret itself is never part of it.
 *
 * @param id key id
 * @param name key name
 * @param prefix the key's prefix, e.g. {@code pp_sandbox_}
 * @param preview the key with its middle hidden, e.g. {@code pp_sandbox_3f9a...d7e8}
 * @param createdAt creation time, ISO 8601
 * @param lastUsedAt last use, ISO 8601, or {@code null} for a key never used
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IdentityKey(
    @JsonProperty("id") String id,
    @JsonProperty("name") String name,
    @JsonProperty("prefix") String prefix,
    @JsonProperty("preview") String preview,
    @JsonProperty("createdAt") String createdAt,
    @JsonProperty("lastUsedAt") @Nullable String lastUsedAt) {}
