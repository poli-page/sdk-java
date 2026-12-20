package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The service account a service key belongs to.
 *
 * @param id service account id
 * @param name service account name
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IdentityServiceAccount(
    @JsonProperty("id") String id, @JsonProperty("name") String name) {}
