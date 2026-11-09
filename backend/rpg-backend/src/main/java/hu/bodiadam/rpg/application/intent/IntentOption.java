package hu.bodiadam.rpg.application.intent;

public record IntentOption(String name, String description) {

    public IntentOption {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Intent name must not be null or blank");
        if (description == null) throw new IllegalArgumentException("Intent description must not be null");
    }
}