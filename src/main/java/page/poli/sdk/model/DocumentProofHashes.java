package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * The hashes recorded for a document, in {@link DocumentProof#hashes()}.
 *
 * @param pdfSha256 SHA-256 of the PDF, 64 lowercase hex characters
 * @param dataSha256 hash of the render's {@code data} in canonical form, or {@code null} when it
 *     was not recorded
 * @param bundleHash hash of the template bundle, or {@code null} when it was not recorded
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DocumentProofHashes(
    @JsonProperty("pdfSha256") String pdfSha256,
    @JsonProperty("dataSha256") @Nullable String dataSha256,
    @JsonProperty("bundleHash") @Nullable String bundleHash) {}
