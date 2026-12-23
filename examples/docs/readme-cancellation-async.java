import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        RenderInput input = RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001"))
            .build();
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

        // snippet:start
        CompletableFuture<byte[]> future = client.renderAsync().pdf(input);
        ScheduledFuture<?> deadline = scheduler.schedule(() -> future.cancel(true),
            5, TimeUnit.SECONDS);

        future
            .thenAccept(pdf -> { /* … */ })
            .whenComplete((res, err) -> deadline.cancel(false));
        // snippet:end

        future.join();
        scheduler.shutdown();
    }
}
