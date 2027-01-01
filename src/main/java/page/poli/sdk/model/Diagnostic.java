package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

/**
 * Something a render did without failing, listed in {@link DocumentDescriptor#diagnostics()}.
 *
 * <p>{@link #kind} says what happened ({@code "clipped"}, {@code "missing-asset"}, {@code
 * "dropped-font"}, {@code "missing-character"}, {@code "ignored-attribute"}, {@code
 * "ignored-style"}, …). It is an open set: the SDK returns whatever the API sends, unchanged.
 *
 * @param kind what happened
 * @param message the API's description of it
 * @param elementId the element concerned, sent for {@code clipped}; {@code null} when not sent
 * @param path the file concerned, sent for {@code missing-asset} and {@code dropped-font}; {@code
 *     null} when not sent
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Diagnostic(
    @JsonProperty("kind") String kind,
    @JsonProperty("message") String message,
    @JsonProperty("elementId") @JsonInclude(JsonInclude.Include.NON_NULL)
        @Nullable String elementId,
    @JsonProperty("path") @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String path) {}
