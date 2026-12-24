// Demonstrates: client.render().preview(input) — the HTML preview, nothing stored.
import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentPreviewResult;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        RenderInput input = RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001", "total", 1280))
            .build();

        DocumentPreviewResult preview = client.render().preview(input);

        System.out.println("Preview: " + preview.pageCount() + " page(s)");
        System.out.println(preview.html());
    }
}
