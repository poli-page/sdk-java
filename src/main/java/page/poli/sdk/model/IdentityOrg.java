package page.poli.sdk.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The organization a request acts for.
 *
 * @param id organization id
 * @param slug organization slug
 * @param name organization name
 * @param tier plan tier; an open set
 * @param lifecycleStatus lifecycle status, e.g. {@code "active"}; an open set
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IdentityOrg(
    @JsonProperty("id") String id,
    @JsonProperty("slug") String slug,
    @JsonProperty("name") String name,
    @JsonProperty("tier") String tier,
    @JsonProperty("lifecycleStatus") String lifecycleStatus) {}
