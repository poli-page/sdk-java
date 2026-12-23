import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentDescriptor;

class Example {
    private static final Logger log = LoggerFactory.getLogger(Example.class);

    public static void main(String[] args) {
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
        doc.deleteAfter().ifPresent(at -> log.info("{} is deleted at {}", doc.documentId(), at));
        // snippet:end
    }
}
