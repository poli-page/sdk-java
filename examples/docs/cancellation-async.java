import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageException;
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

        CompletableFuture<byte[]> future = client.renderAsync().pdf(input);

        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        timer.schedule(() -> future.cancel(true), 5, TimeUnit.SECONDS);

        try {
            byte[] pdf = future.get();
        } catch (CancellationException e) {
            PoliPageException aborted = (PoliPageException) e.getCause(); // code() == "aborted"
        } finally {
            timer.shutdownNow();
        }
    }
}
