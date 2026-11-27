package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleDrivePlanImportTest {
    @TempDir
    Path directory;

    @Test
    void rejectsUnexpectedCallbackAndKeepsWaitingForGenuineCancellation() throws IOException {
        Path configuration = Files.writeString(directory.resolve("client.json"),
                """
                {"installed":{"client_id":"example-client","client_secret":"unused-test-value"}}
                """);

        IOException failure = assertThrows(IOException.class,
                () -> new GoogleDrivePlanImport().importPlan(configuration, authorization -> {
                    Map<String, String> parameters = Arrays.stream(authorization.getRawQuery().split("&"))
                            .map(pair -> pair.split("=", 2))
                            .collect(Collectors.toMap(pair -> pair[0],
                                    pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
                    assertEquals("accounts.google.com", authorization.getHost());
                    assertEquals("https://www.googleapis.com/auth/drive.file", parameters.get("scope"));
                    assertEquals("S256", parameters.get("code_challenge_method"));
                    assertEquals("true", parameters.get("trigger_onepick"));
                    URI callback = URI.create(parameters.get("redirect_uri"));
                    assertEquals("127.0.0.1", callback.getHost());
                    assertEquals(400, callbackStatus(callback + "?state=wrong&code=fake&picked_file_ids=fake"));
                    assertEquals(400, callbackStatus(callback + "?state=" + parameters.get("state")
                            + "&error=access_denied"));
                }));

        assertTrue(failure.getMessage().contains("katkestati"));
    }

    private static int callbackStatus(String url) {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
