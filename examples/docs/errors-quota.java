import java.util.Map;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.PoliPageErrorCode;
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

        try {
            byte[] pdf = client.render().pdf(input);
            // ...
        } catch (PoliPageException ex) {
            if (PoliPageErrorCode.QUOTA_EXCEEDED.equals(ex.code())) {
                // Never retried by the SDK: it lasts until the monthly reset.
                return;
            }
            throw ex;
        }
    }
}
