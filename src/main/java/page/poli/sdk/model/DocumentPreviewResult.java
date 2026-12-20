package page.poli.sdk.model;

/**
 * Result of {@code client.documents().preview(id)} and {@code client.render().preview(input)}. The
 * deployed API responds with {@code text/html} directly (not a JSON envelope) and exposes the page
 * count via the {@code X-Document-Page-Count} response header — the SDK assembles this envelope
 * from those two pieces.
 *
 * @param html the paginated HTML body (of the stored document, or of the render preview)
 * @param pageCount number of pages — {@code 0} if the {@code X-Document-Page-Count} header was
 *     missing or malformed
 */
public record DocumentPreviewResult(String html, int pageCount) {}
