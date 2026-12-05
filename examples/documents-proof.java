// Demonstrates: client.documents().proof(id) — the signed proof of a document's generation.
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.DocumentProofResult;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        DocumentProofResult result = client.documents().proof("doc_abc123");

        // The recorded hashes. `pdfSha256()` is the descriptor's `sha256()`.
        System.out.println("PDF sha256: " + result.proof().hashes().pdfSha256());
        // `state()` is `available`, `deleted` or `expired` today: the proof
        // answers for a deleted or expired document too.
        System.out.println("State: " + result.proof().document().state());

        // The same payload, signed by Poli Page as a compact JWS (ES256). The SDK
        // does not verify it: fetch /.well-known/jwks.json and use a JOSE library.
        System.out.println("JWS: " + result.jws());
    }
}
