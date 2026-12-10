package hu.bodiadam.rpg.application.intent;

import java.util.HashSet;
import java.util.List;

public record IntentClassificationRequest(String message, List<IntentOption> allowedIntents, List<String> presentCharacterNames) {

    //We use this weird format so that it is unlikely to be used as an intent name by accident.
    public static final String NO_MATCH_TOKEN = "__NO_MATCH__";

    public IntentClassificationRequest(String message, List<IntentOption> allowedIntents) {
        this(message, allowedIntents, List.of());
    }

    public IntentClassificationRequest {
        if (message == null || message.isBlank()) throw new IllegalArgumentException("Message must not be null or blank");
        if (allowedIntents == null || allowedIntents.isEmpty()) throw new IllegalArgumentException("Allowed intents must not be null or empty");

        var names = new HashSet<String>();
        for (var option : allowedIntents) {
            if (option == null) throw new IllegalArgumentException("Allowed intent must not be null");
            if (NO_MATCH_TOKEN.equals(option.name())) throw new IllegalArgumentException("Reserved intent name: " + option.name());
            if (!names.add(option.name())) throw new IllegalArgumentException("Duplicate allowed intent name: " + option.name());
        }
        allowedIntents = List.copyOf(allowedIntents);
        presentCharacterNames = List.copyOf(presentCharacterNames);
    }

    public void validateClassification(IntentClassification classification) {
        if (classification == null) throw new IllegalArgumentException("Classification must not be null");
        requireKnownLabel(classification.intentName());
        classification.scores().keySet().forEach(this::requireKnownLabel);
    }

    private void requireKnownLabel(String name) {
        if (!NO_MATCH_TOKEN.equals(name) && allowedIntents.stream().noneMatch(option -> option.name().equals(name))) {
            throw new IllegalArgumentException("Unknown classification label: " + name);
        }
    }
}