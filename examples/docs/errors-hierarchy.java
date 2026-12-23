import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageAuthException;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.exception.PoliPageRateLimitException;
import page.poli.sdk.input.RenderInput;

class Example {
    private static final Logger logger = LoggerFactory.getLogger(Example.class);

    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        RenderInput input = RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001", "total", 1280))
            .build();

        try {
            byte[] pdf = client.render().pdf(input);
        } catch (PoliPageRateLimitException rl) {
            queueForLater(rl.retryAfter());
        } catch (PoliPageAuthException auth) {
            refreshCredentials();
        } catch (PoliPageException other) {
            logger.error("poli failure: code={} status={} requestId={}",
                other.code(), other.statusCode(), other.requestId(), other);
            throw other;
        }
    }

    // Replace these two with your application's own handling.
    private static void queueForLater(Duration retryAfter) {
        // null when the API sent no Retry-After header.
        Duration wait = retryAfter != null ? retryAfter : Duration.ofMinutes(1);
        System.out.println("rate limited, retry after " + wait);
    }

    private static void refreshCredentials() {
        System.out.println("API key rejected");
    }
}
