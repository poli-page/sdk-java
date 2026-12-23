import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.input.RenderInput;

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

        Thread worker = Thread.currentThread();

        ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        timer.schedule(worker::interrupt, 5, TimeUnit.SECONDS);

        try {
            byte[] pdf = client.render().pdf(input);
        } catch (PoliPageException ex) {
            if ("aborted".equals(ex.code())) {
                System.out.println("cancelled");
            } else {
                throw ex;
            }
        } finally {
            timer.shutdownNow();
        }
    }
}
