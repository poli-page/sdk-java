import java.time.Duration;
import page.poli.sdk.PoliPageClient;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .requestTimeout(Duration.ofSeconds(30))
            .maxRetries(3)
            .retryDelay(Duration.ofMillis(250))
            .onRetry(event -> System.out.println(
                "retry attempt=" + event.attempt() + " reason=" + event.reason()))
            .onError(err -> System.err.println("terminal: " + err.getMessage()))
            .build();
    }
}
