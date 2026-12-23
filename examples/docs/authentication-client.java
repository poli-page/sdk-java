import page.poli.sdk.PoliPageClient;

class Example {
    public static void main(String[] args) {
        // snippet:start
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        // snippet:end
    }
}
