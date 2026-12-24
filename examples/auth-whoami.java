// Demonstrates: client.auth().whoami() — the key, its auth mode and organization.
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.Identity;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        Identity identity = client.auth().whoami();

        System.out.println("Authenticated by " + identity.auth().mode());
        if (identity.org() != null) {
            System.out.println("Organization: " + identity.org().name());
        }
    }
}
