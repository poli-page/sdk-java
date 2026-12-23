import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.exception.PoliPageAuthException;
import page.poli.sdk.exception.PoliPageException;
import page.poli.sdk.exception.PoliPageNotFoundException;
import page.poli.sdk.exception.PoliPageRateLimitException;
import page.poli.sdk.exception.PoliPageValidationException;
import page.poli.sdk.input.RenderInput;

class Example {
    private static final Logger logger = LoggerFactory.getLogger(Example.class);

    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        handle(client, RenderInput.builder()
            .project("billing")
            .template("invoice")
            .data(Map.of("invoiceNumber", "INV-001"))
            .build());
    }

    static String handle(PoliPageClient client, RenderInput input) {
        // snippet:start
        try {
            byte[] pdf = client.render().pdf(input);
        } catch (PoliPageAuthException e) {
            refreshCredentials();
        } catch (PoliPageRateLimitException e) {
            queueForLater(e.retryAfter());
        } catch (PoliPageNotFoundException e) {
            return notFound();
        } catch (PoliPageValidationException e) {
            return badRequest(e.getMessage());
        } catch (PoliPageException e) {
            logger.error("Poli Page error: code={} status={} requestId={}",
                e.code(), e.statusCode(), e.requestId(), e);
            throw e;
        }
        // snippet:end
        return "ok";
    }

    // Stand in for your application.
    static void refreshCredentials() {}

    static void queueForLater(Duration retryAfter) {}

    static String notFound() {
        return "not found";
    }

    static String badRequest(String message) {
        return message;
    }
}
