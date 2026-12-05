package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The answer of {@code documents().proof(id)}: the proof and the same payload signed by Poli Page.
 * The SDK does not verify the signature: fetch {@code /.well-known/jwks.json} and use a JOSE
 * library to check it offline.
 *
 * @param proof the proof payload
 * @param jws the same payload signed, as a compact JWS (ES256)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DocumentProofResult(
    @JsonProperty("proof") DocumentProof proof, @JsonProperty("jws") String jws) {}
