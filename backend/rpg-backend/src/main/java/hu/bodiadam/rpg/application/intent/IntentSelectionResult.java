package hu.bodiadam.rpg.application.intent;

import java.util.Optional;

public record IntentSelectionResult(Status status, Optional<IntentOption> selectedIntent, Optional<Double> confidence, Optional<IntentClassifierFailure> providerFailure) {

    public enum Status {
        MATCHED,
        NO_MATCH,
        NEEDS_CLARIFICATION,
        INVALID_RESPONSE,
        PROVIDER_FAILURE
    }

    public IntentSelectionResult {
        if (status == null || selectedIntent == null || confidence == null || providerFailure == null) throw new IllegalArgumentException("Status and selected intent and confidence and provider failure must not be null");
        if (status == Status.MATCHED && selectedIntent.isEmpty()) throw new IllegalArgumentException("MATCHED requires a selected intent");
        if (status != Status.MATCHED && selectedIntent.isPresent()) throw new IllegalArgumentException("Only MATCHED may expose a selected intent");
        if (selectedIntent.isPresent() && IntentClassificationRequest.NO_MATCH_TOKEN.equals(selectedIntent.get().name())) {
            throw new IllegalArgumentException("The no-match token cannot be selected as an intent");
        }
        boolean failed = status == Status.INVALID_RESPONSE || status == Status.PROVIDER_FAILURE;
        if (failed != providerFailure.isPresent() || failed == confidence.isPresent()) {
            throw new IllegalArgumentException("Confidence or provider failure does not match status");
        }

        if (confidence.isPresent()) {
            double value = confidence.get();
            if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
                throw new IllegalArgumentException("Confidence must be finite and between 0 and 1");
            }
        }
    }
}