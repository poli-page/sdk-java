package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * The proof of a document's generation. The SDK validates none of its values: {@code type}, {@code
 * version} and {@code document.state} come back as the API sent them. A field this record does not
 * know is dropped; {@link DocumentProofResult#jws()} still holds it.
 *
 * @param iss issuer of the proof
 * @param iat issue time, seconds since the epoch
 * @param type kind of proof, {@code "poli-page.document-proof"} today
 * @param version version of the payload layout, {@code 1} today
 * @param document the document the proof is about
 * @param hashes the recorded hashes
 * @param engineVersion version of the rendering engine, or {@code null} when it was not recorded
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DocumentProof(
    @JsonProperty("iss") String iss,
    @JsonProperty("iat") long iat,
    @JsonProperty("type") String type,
    @JsonProperty("version") int version,
    @JsonProperty("document") DocumentProofDocument document,
    @JsonProperty("hashes") DocumentProofHashes hashes,
    @JsonProperty("engineVersion") @Nullable String engineVersion) {}
