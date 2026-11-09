package hu.bodiadam.rpg.application.intent;

import java.util.Objects;

public class IntentClassifierException extends Exception {

    private final IntentClassifierFailure failure;

    public IntentClassifierException(IntentClassifierFailure failure, String message) {
        super(message);
        this.failure = Objects.requireNonNull(failure, "failure");
    }

    public IntentClassifierFailure failure() {
        return failure;
    }
}