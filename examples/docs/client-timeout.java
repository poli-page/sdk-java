import java.time.Duration;
import page.poli.sdk.PoliPageClient;

class Example {
    public static void main(String[] args) {
        // snippet:start
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .requestTimeout(Duration.ofSeconds(5))
            .build();
        // snippet:end
    }
}
