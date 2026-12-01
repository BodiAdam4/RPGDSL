package hu.bodiadam.rpg.application.intent;

import static hu.bodiadam.rpg.application.intent.IntentClassificationRequest.NO_MATCH_TOKEN;
import static hu.bodiadam.rpg.application.intent.IntentClassifierFailure.*;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

final class IntentProviderSupport {

    private static final Logger log = LoggerFactory.getLogger(IntentProviderSupport.class);

    private IntentProviderSupport() {
    }

    static Map<String, String> choices(IntentClassificationRequest request) {
        var choices = new LinkedHashMap<String, String>();
        for (var option : request.allowedIntents()) {
            choices.put(option.name(), option.description());
        }
        choices.put(NO_MATCH_TOKEN, "No available action clearly matches the player's message.");
        return choices;
    }

    static void requireApiKey(String provider, String apiKey) throws IntentClassifierException {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IntentClassifierException(MISSING_CONFIGURATION, provider + " API key is missing");
        }
    }

    static JsonNode send(HttpClient client, ObjectMapper mapper, HttpRequest request, String provider)
            throws IntentClassifierException {
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IntentClassifierException(INTERRUPTED, provider + " request was interrupted");
        } catch (IOException exception) {
            log.warn("{} request failed: {}", provider, exception.toString());
            throw new IntentClassifierException(UNAVAILABLE,
                    provider + " request failed (" + exception.getClass().getSimpleName() + ")");
        }

        if (response.statusCode() != 200) {
            log.warn("{} returned HTTP {}: {}", provider, response.statusCode(), abbreviate(response.body()));
            throw new IntentClassifierException(UNAVAILABLE, provider + " returned HTTP " + response.statusCode());
        }
        log.info("{} responded HTTP 200: {}", provider, abbreviate(response.body()));
        return readJson(mapper, response.body(), provider);
    }

    private static String abbreviate(String body) {
        if (body == null) return "";
        return body.length() <= 1000 ? body : body.substring(0, 1000) + "...";
    }

    static JsonNode readJson(ObjectMapper mapper, String body, String provider) throws IntentClassifierException {
        try {
            return mapper.readTree(body);
        } catch (JacksonException exception) {
            throw new IntentClassifierException(INVALID_RESPONSE, provider + " returned invalid JSON");
        }
    }

    static double probability(JsonNode value, String provider) throws IntentClassifierException {
        double probability = value.isNumber() ? value.doubleValue(Double.NaN) : Double.NaN;
        if (!Double.isFinite(probability) || probability < 0.0 || probability > 1.0) {
            throw new IntentClassifierException(INVALID_RESPONSE, provider + " returned an invalid probability");
        }
        return probability;
    }

    static IntentClassification classification(IntentClassificationRequest request, String provider,
                                               JsonNode label, JsonNode confidence, Map<String, Double> scores) throws IntentClassifierException {
        if (!label.isString() || label.stringValue().isBlank()) {
            throw new IntentClassifierException(INVALID_RESPONSE, provider + " did not return an intent name");
        }
        var result = new IntentClassification(label.stringValue(), probability(confidence, provider), scores);
        try {
            request.validateClassification(result);
        } catch (IllegalArgumentException exception) {
            throw new IntentClassifierException(UNKNOWN_LABEL, provider + " returned an unknown intent name");
        }
        return result;
    }
}
