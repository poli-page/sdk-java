import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .onRetry(event -> System.out.printf(
                "retry attempt=%d delay=%s reason=%s status=%s%n",
                event.attempt(), event.delay(), event.reason(), event.statusCode()))
            .onError(err -> System.err.println("terminal: " + err.getMessage()))
            .build();

        RenderInput input = RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001", "total", 1280))
            .build();

        byte[] pdf = client.render().pdf(input);
    }
}
