import java.util.List;
import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.Thumbnail;
import page.poli.sdk.model.ThumbnailFormat;
import page.poli.sdk.model.ThumbnailOptions;

class Example {
    // Stands in for your own database.
    static class Database {
        Database invoices() {
            return this;
        }

        void update(String invoiceNumber, String documentId) {}
    }

    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        Database db = new Database();

        // snippet:start
        // 1. Render and store
        DocumentDescriptor doc = client.render().document(RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001"))
            .metadata(Map.of("customerId", "cust_123"))
            .build());

        // 2. Persist the document ID
        db.invoices().update("INV-001", doc.documentId());

        // 3. Later, fetch a fresh presigned URL + download
        DocumentDescriptor fresh = client.documents().get(doc.documentId());
        byte[] pdf = client.documents().downloadPdf(fresh);

        // 4. Generate thumbnails (Starter+ tier)
        List<Thumbnail> thumbs = client.documents().thumbnails(doc.documentId(),
            ThumbnailOptions.builder()
                .shortSide(320)
                .format(ThumbnailFormat.PNG)
                .build());

        // 5. Soft-delete when done
        client.documents().delete(doc.documentId());
        // snippet:end
    }
}
