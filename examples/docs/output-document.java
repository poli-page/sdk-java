import java.net.URI;
import java.net.URL;
import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentDescriptor;

class Example {
    public static void main(String[] args) throws Exception {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        RenderInput input = RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001", "total", 1280))
            .build();

        // snippet:start
        DocumentDescriptor doc = client.render().document(input);
        URL url = URI.create(doc.presignedPdfUrl()).toURL();
        // snippet:end
    }
}
