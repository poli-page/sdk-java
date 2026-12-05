package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * The answer of {@code documents().verify(...)}: the documents of the key's organization,
 * environment and project scope whose PDF has the hash, newest first. No match is an empty list,
 * never an error.
 *
 * @param matches the matching documents
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VerifyResult(@JsonProperty("matches") List<IntegrityMatch> matches) {}
