package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * Who a key is, as {@code client.auth().whoami()} returns it: how the request authenticated, the
 * key and the organization. The API's {@code user} field, set for a dashboard session only, is not
 * part of the SDK's answer.
 *
 * @param auth how the request authenticated
 * @param key the API key that made the request; {@code null} when the request used no key
 * @param org the organization the request acts for; {@code null} when it has none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Identity(
    @JsonProperty("auth") IdentityAuth auth,
    @JsonProperty("key") @Nullable IdentityKey key,
    @JsonProperty("org") @Nullable IdentityOrg org) {}
