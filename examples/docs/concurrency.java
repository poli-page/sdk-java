import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;
import page.poli.sdk.model.DocumentDescriptor;

class Example {
    // Stands in for your own type.
    record Invoice(String number) {
        Map<String, Object> toData() {
            return Map.of("invoiceNumber", number);
        }
    }

    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        List<Invoice> invoices = List.of(new Invoice("INV-001"), new Invoice("INV-002"));

        // snippet:start
        List<CompletableFuture<DocumentDescriptor>> tasks = invoices.stream()
            .map(invoice -> client.renderAsync().document(RenderInput.builder()
                .project("billing")
                .template("invoice")
                .data(invoice.toData())
                .build()))
            .toList();

        CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0]))
            .thenApply(v -> tasks.stream().map(CompletableFuture::join).toList())
            .thenAccept(results -> { /* … */ });
        // snippet:end

        tasks.forEach(CompletableFuture::join);
    }
}
