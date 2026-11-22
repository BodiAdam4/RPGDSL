package hu.bodiadam.rpg.application.intent;

import static hu.bodiadam.rpg.application.intent.IntentSelectionResult.Status.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IntentSelectionServiceTest {

    private static final IntentOption LOOK = new IntentOption("look", "Look around");
    private static final IntentOption WAIT = new IntentOption("wait_here", "Wait here");
    private static final double THRESHOLD = 0.75;

    private final IntentClassificationRequest request =
            new IntentClassificationRequest("Megnézem a szobát", List.of(WAIT, LOOK));

    @Test
    void allowedLabelAboveThresholdMatches() {
        var result = select("look", 0.90);

        assertResult(result, MATCHED, Optional.of(LOOK),
                Optional.of(0.90), Optional.empty());
        assertSame(LOOK, result.selectedIntent().orElseThrow());
    }

    @Test
    void allowedLabelExactlyAtThresholdMatches() {
        assertResult(select("look", THRESHOLD), MATCHED, Optional.of(LOOK),
                Optional.of(THRESHOLD), Optional.empty());
    }

    @Test
    void allowedLabelBelowThresholdRequiresClarificationWithoutSelectedIntent() {
        assertResult(select("look", 0.74), NEEDS_CLARIFICATION, Optional.empty(),
                Optional.of(0.74), Optional.empty());
    }

    @Test
    void noMatchLabelCannotBeExecutedEvenWithHighConfidence() {
        assertResult(select(IntentClassificationRequest.NO_MATCH_TOKEN, 0.99),
                NO_MATCH, Optional.empty(), Optional.of(0.99), Optional.empty());
    }

    @Test
    void unknownLabelIsInvalidProviderResponseEvenAboveThreshold() {
        assertResult(select("open_door", 0.99), INVALID_RESPONSE,
                Optional.empty(), Optional.empty(),
                Optional.of(IntentClassifierFailure.UNKNOWN_LABEL));
    }

    @Test
    void unknownScoreLabelIsInvalidProviderResponse() {
        var fake = new FakeClassifier(
                new IntentClassification("look", 0.90, Map.of("open_door", 0.15)),
                null);

        var result = new IntentSelectionService(fake, THRESHOLD).select(request);

        assertResult(result, INVALID_RESPONSE, Optional.empty(),
                Optional.empty(), Optional.of(IntentClassifierFailure.UNKNOWN_LABEL));
    }

    @Test
    void providerExceptionBecomesProviderError() {
        var fake = new FakeClassifier(null, new IntentClassifierException(
                IntentClassifierFailure.UNAVAILABLE, "Provider unavailable"));

        var result = new IntentSelectionService(fake, THRESHOLD).select(request);

        assertResult(result, PROVIDER_FAILURE, Optional.empty(), Optional.empty(),
                Optional.of(IntentClassifierFailure.UNAVAILABLE));
        assertEquals(List.of(request), fake.requests);
    }

    @Test
    void passesRequestExactlyOnceWithAllowedIntentsInDeclarationOrder() {
        var fake = new FakeClassifier(new IntentClassification("look", 0.90, Map.of()), null);

        var result = new IntentSelectionService(fake, THRESHOLD).select(request);

        assertResult(result, MATCHED, Optional.of(LOOK),
                Optional.of(0.90), Optional.empty());
        assertEquals(1, fake.requests.size());
        assertSame(request, fake.requests.getFirst());
        assertEquals(List.of("wait_here", "look"), fake.requests.getFirst()
                .allowedIntents().stream().map(IntentOption::name).toList());
    }

    @Test
    void leavesProviderScoresUnchanged() {
        var scores = new LinkedHashMap<String, Double>();
        scores.put("wait_here", 0.30);
        scores.put("look", 0.90);
        var classification = new IntentClassification("look", 0.90, scores);
        var fake = new FakeClassifier(classification, null);

        var result = new IntentSelectionService(fake, THRESHOLD).select(request);

        assertResult(result, MATCHED, Optional.of(LOOK),
                Optional.of(0.90), Optional.empty());
        assertEquals(Map.of("wait_here", 0.30, "look", 0.90), classification.scores());
        assertEquals(List.of("wait_here", "look"), List.copyOf(classification.scores().keySet()));
        assertEquals(classification.scores(), scores);
    }

    @Test
    void rejectsInvalidThresholdsAtConstruction() {
        var fake = new FakeClassifier(null, null);

        for (Double threshold : new Double[] {
                null, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -0.01, 1.01
        }) {
            assertThrows(IllegalArgumentException.class,
                    () -> new IntentSelectionService(fake, threshold));
        }

        assertTrue(fake.requests.isEmpty());
    }

    @Test
    void restoresInterruptFlagWhenProviderReportsInterruption() {
        var fake = new FakeClassifier(null, new IntentClassifierException(
                IntentClassifierFailure.INTERRUPTED, "Provider interrupted"));

        try {
            var result = new IntentSelectionService(fake, THRESHOLD).select(request);

            assertResult(result, PROVIDER_FAILURE, Optional.empty(), Optional.empty(),
                    Optional.of(IntentClassifierFailure.INTERRUPTED));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    private IntentSelectionResult select(String label, double confidence) {
        var fake = new FakeClassifier(new IntentClassification(label, confidence, Map.of()), null);
        return new IntentSelectionService(fake, THRESHOLD).select(request);
    }

    private static void assertResult(
            IntentSelectionResult actual,
            IntentSelectionResult.Status status,
            Optional<IntentOption> selectedIntent,
            Optional<Double> confidence,
            Optional<IntentClassifierFailure> providerFailure) {
        assertEquals(new IntentSelectionResult(status, selectedIntent, confidence, providerFailure),
                actual);
    }

    private static final class FakeClassifier implements IntentClassifier {

        private final IntentClassification answer;
        private final IntentClassifierException failure;
        private final List<IntentClassificationRequest> requests = new ArrayList<>();

        private FakeClassifier(IntentClassification answer, IntentClassifierException failure) {
            this.answer = answer;
            this.failure = failure;
        }

        @Override
        public IntentClassification classify(IntentClassificationRequest request)
                throws IntentClassifierException {
            requests.add(request);
            if (failure != null) {
                throw failure;
            }
            return answer;
        }
    }
}