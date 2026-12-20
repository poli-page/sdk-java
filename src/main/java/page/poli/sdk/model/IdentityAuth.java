package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * How a request authenticated. The values are what the API sends; the SDK validates none of them.
 *
 * @param mode {@code "api-key"} or {@code "session"} today; an open set
 * @param keyType {@code "standard"} or {@code "service"} for a key, else {@code null}
 * @param environment name of the key's environment, or {@code null}
 * @param role {@code "owner"}, {@code "admin"} or {@code "developer"} for a session, else {@code
 *     null}
 * @param expiresAt expiry of the key or the session, ISO 8601, or {@code null}
 * @param projects ids of the projects the key is limited to, or {@code null} when it is not limited
 * @param serviceAccount the service account of a service key, or {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IdentityAuth(
    @JsonProperty("mode") String mode,
    @JsonProperty("keyType") @Nullable String keyType,
    @JsonProperty("environment") @Nullable String environment,
    @JsonProperty("role") @Nullable String role,
    @JsonProperty("expiresAt") @Nullable String expiresAt,
    @JsonProperty("projects") @Nullable List<String> projects,
    @JsonProperty("serviceAccount") @Nullable IdentityServiceAccount serviceAccount) {}
