// Demonstrates: client.documents().verifyFile(path) — is this PDF one Poli Page rendered for you?
import java.nio.file.Path;
import page.poli.sdk.PoliPageClient;
import page.poli.sdk.model.IntegrityMatch;
import page.poli.sdk.model.VerifyResult;

class Example {
    public static void main(String[] args) {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        // The file is hashed on this machine and read as a stream: only its
        // SHA-256 is sent. Use verifyBytes(bytes) for a PDF already in memory,
        // or verify(sha256) for a hash you already have.
        VerifyResult result = client.documents().verifyFile(Path.of("invoice.pdf"));

        if (result.matches().isEmpty()) {
            System.out.println("No document of this key's scope has this hash.");
            return;
        }
        for (IntegrityMatch match : result.matches()) {
            System.out.println(match.documentId() + " rendered " + match.createdAt()
                + " (" + match.state() + ")");
        }
    }
}
