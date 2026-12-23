import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;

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

        Files.deleteIfExists(Path.of("./invoice.pdf"));

        // snippet:start
        try (InputStream stream = client.render().pdfStream(input)) {
            Files.copy(stream, Path.of("./invoice.pdf"));
        }
        // snippet:end
    }
}
