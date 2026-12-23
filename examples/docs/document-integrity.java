import java.nio.file.Path;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.DocumentDescriptor;
import page.poli.sdk.model.DocumentProofResult;
import page.poli.sdk.model.VerifyResult;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();
        DocumentDescriptor doc = client.documents().get("doc_abc123");

        // snippet:start
        // The proof of a document's generation: the recorded hashes, signed by Poli Page.
        DocumentProofResult result = client.documents().proof(doc.documentId());
        result.proof().hashes().pdfSha256();   // equals doc.sha256()
        result.jws();                           // the same payload as a compact JWS (ES256)

        // Is this PDF one Poli Page rendered for you? Hash it locally, then ask.
        VerifyResult found = client.documents().verifyFile(Path.of("invoice.pdf"));
        found.matches();                        // empty when there is no match
        // snippet:end
    }
}
