package hu.bodiadam.rpg.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GeminiChatClient {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final String apiKey;
    private final String model;

    public GeminiChatClient(
            @Value("${GEMINI_API_KEY:}") String apiKey,
            @Value("${game.narration.model:gemini-3.5-flash-lite}") String model ){
        this.apiKey = apiKey;
        this.model = model;
    }

    public String generate(String prompt) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "Gemini API key is missing. Set GEMINI_API_KEY in the environment before starting a game.");
        }

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("x-goog-api-key", apiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(buildRequestBody(prompt)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "Gemini request failed with status " + response.statusCode() + ": " + response.body());
            }

            return extractText(response.body());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Gemini API call was interrupted.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to call Gemini API.", exception);
        }
    }

    private String buildRequestBody(String prompt) throws Exception {
        ObjectNode body = OBJECT_MAPPER.createObjectNode();

        body.putObject("systemInstruction")
                .putArray("parts").addObject()
                .put("text", """
                Rewrite each line in outputs in the language of the original text.
                Use initPrompt and the scene, actor, and item descriptions for tone and background.
                Use the original lines as the source of truth for actions, outcomes, speakers, and quantities.
                Return a JSON object with an outputs array containing one rewritten line
                for each original line, in the same order.
                Preserve dialogue prefixes exactly, including the space after the colon.
                Keep narration free of speaker prefixes and leave empty lines empty.
                """);

        body.putArray("contents").addObject()
                .putArray("parts").addObject()
                .put("text", prompt);

        var config = body.putObject("generationConfig");
        config.put("responseMimeType", "application/json");
        config.putObject("thinkingConfig").put("thinkingLevel", "LOW");

        var schema = config.putObject("responseJsonSchema");
        schema.put("type", "object");
        schema.putArray("required").add("outputs");

        var outputs = schema.putObject("properties").putObject("outputs");
        outputs.put("type", "array");
        outputs.putObject("items").put("type", "string");

        return OBJECT_MAPPER.writeValueAsString(body);
    }

    private String extractText(String responseBody) throws Exception {
        JsonNode textNode = OBJECT_MAPPER.readTree(responseBody)
                .path("candidates")
                .path(0)
                .path("content")
                .path("parts")
                .path(0)
                .path("text");

        if (textNode.isMissingNode() || textNode.isNull() || textNode.asText().isBlank()) {
            throw new IllegalStateException("Gemini response did not contain text: " + responseBody);
        }

        return textNode.asText();
    }
}
