import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import page.poli.sdk.PoliPageClient;

class Example {
    public static void main(String[] args) {
        // Stand-in for your metrics library's counters.
        Map<String, LongAdder> retries = new ConcurrentHashMap<>();

        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .onRetry(event -> retries
                .computeIfAbsent(
                    event.reason() + " attempt=" + event.attempt(), key -> new LongAdder())
                .increment())
            .build();
    }
}
