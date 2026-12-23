import java.util.Map;
import java.util.concurrent.CompletableFuture;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        // snippet:start
        CompletableFuture<byte[]> future = client.renderAsync().pdf(RenderInput.builder()
            .project("getting-started")
            .template("welcome")
            .data(Map.of("name", "SDK Demo"))
            .build());

        byte[] pdf = future.join();
        // snippet:end
    }
}
