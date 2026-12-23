import java.net.URI;
import java.time.Duration;
import page.poli.sdk.PoliPageClient;

class Example {
    public static void main(String[] args) {
        Metrics metrics = new Metrics();
        Sentry sentry = new Sentry();

        // snippet:start
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .baseUrl(URI.create("https://api.poli.page"))
            .maxRetries(2)
            .retryDelay(Duration.ofMillis(500))
            .requestTimeout(Duration.ofSeconds(60))
            .onRetry(event -> metrics.counter("poli.retry")
                .tag("attempt", String.valueOf(event.attempt()))
                .increment())
            .onError(error -> sentry.captureException(error))
            .build();
        // snippet:end
    }
}
