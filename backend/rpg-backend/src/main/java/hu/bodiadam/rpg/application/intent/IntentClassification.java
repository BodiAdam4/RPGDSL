package hu.bodiadam.rpg.application.intent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record IntentClassification(String intentName, double confidence, Map<String, Double> scores) {

    public IntentClassification {
        if (intentName == null || intentName.isBlank()) throw new IllegalArgumentException("Classified intent name must not be null or blank");
        requireProbability(confidence, "Confidence");

        if (scores == null) throw new IllegalArgumentException("Scores must not be null");
        var copy = new LinkedHashMap<String, Double>();
        for (var entry : scores.entrySet()) {
            String name = entry.getKey();
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Score label must not be null or blank");
            requireProbability(entry.getValue(), "Score for " + name);
            copy.put(name, entry.getValue());
        }
        scores = Collections.unmodifiableMap(copy);
    }

    private static void requireProbability(Double value, String field) {
        if (value == null || !Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(field + " must be finite and between 0 and 1");
        }
    }
}