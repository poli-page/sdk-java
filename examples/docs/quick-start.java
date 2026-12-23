import page.poli.sdk.PoliPageClient;
import page.poli.sdk.input.RenderInput;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public class Main {
    public static void main(String[] args) throws Exception {
        PoliPageClient client = PoliPageClient.builder()
            .apiKey(System.getenv("POLI_PAGE_API_KEY"))
            .build();

        byte[] pdf = client.render().pdf(RenderInput.builder()
            .project("getting-started")
            .template("welcome")
            .data(Map.of("name", "SDK Demo"))
            .build());

        Files.write(Path.of("welcome.pdf"), pdf);
    }
}
