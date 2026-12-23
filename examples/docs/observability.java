import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import page.poli.sdk.PoliPageClient;

class Example {
    private static final Logger log = LoggerFactory.getLogger(Example.class);

    public static void main(String[] args) {
        Metrics metrics = new Metrics();
        Sentry sentry = new Sentry();

        // snippet:start
        PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .onRequest(event -> log.debug("→ {} {} (attempt {})",
                event.method(), event.url(), event.attempt()))
            .onResponse(event -> log.debug("← {} in {}ms requestId={}",
                event.status(), event.durationMs(), event.requestId()))
            .onRetry(event -> metrics.counter("poli.retry")
                .tag("attempt", String.valueOf(event.attempt()))
                .increment())
            .onError(error -> sentry.captureException(error))
            .build();
        // snippet:end
    }
}
