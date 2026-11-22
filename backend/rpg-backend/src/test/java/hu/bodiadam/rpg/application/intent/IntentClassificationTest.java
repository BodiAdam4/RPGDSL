package hu.bodiadam.rpg.application.intent;

import static hu.bodiadam.rpg.application.intent.IntentSelectionResult.Status.*;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IntentClassificationTest {

    private static final IntentOption LOOK = new IntentOption("look", "Look around");
    private static final IntentOption WAIT = new IntentOption("wait_here", "Wait here");

    @Test
    void rejectsNullOrBlankIntentOptionName() {
        for (String name : new String[] {null, "", " \t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> new IntentOption(name, "Look"));
        }
    }

    @Test
    void rejectsBlankMessage() {
        for (String message : new String[] {null, "", " \t\n"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new IntentClassificationRequest(message, List.of(LOOK)));
        }
    }

    @Test
    void rejectsNullEmptyOrNullContainingAllowedIntents() {
        assertThrows(IllegalArgumentException.class,
                () -> new IntentClassificationRequest("Look", null));
        assertThrows(IllegalArgumentException.class,
                () -> new IntentClassificationRequest("Look", List.of()));

        var options = new ArrayList<>(List.of(LOOK));
        options.add(null);

        assertThrows(IllegalArgumentException.class,
                () -> new IntentClassificationRequest("Look", options));
    }

    @Test
    void rejectsDuplicateAllowedIntentNames() {
        var duplicate = new IntentOption("look", "Different description");

        assertThrows(IllegalArgumentException.class,
                () -> new IntentClassificationRequest("Look", List.of(LOOK, duplicate)));
    }

    @Test
    void copiesAllowedIntentsDefensively() {
        var options = new ArrayList<>(List.of(WAIT, LOOK));
        var request = new IntentClassificationRequest("Look", options);

        options.clear();

        assertEquals(List.of(WAIT, LOOK), request.allowedIntents());
        assertThrows(UnsupportedOperationException.class, () -> request.allowedIntents().clear());
    }

    @Test
    void rejectsReservedNoMatchCollision() {
        var reserved = new IntentOption(IntentClassificationRequest.NO_MATCH_TOKEN, "Reserved");

        assertThrows(IllegalArgumentException.class,
                () -> new IntentClassificationRequest("Look", List.of(reserved)));
    }

    @Test
    void rejectsNonFiniteAndOutOfRangeConfidence() {
        for (double confidence : new double[] {
                Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -0.01, 1.01
        }) {
            assertThrows(IllegalArgumentException.class,
                    () -> new IntentClassification("look", confidence, Map.of()));
        }

        assertDoesNotThrow(() -> new IntentClassification("look", 0.0, Map.of()));
        assertDoesNotThrow(() -> new IntentClassification("look", 1.0, Map.of()));
    }

    @Test
    void preservesScoreOrderAndImmutability() {
        var scores = new LinkedHashMap<String, Double>();
        scores.put("wait_here", 0.2);
        scores.put("look", 0.8);

        var classification = new IntentClassification("look", 0.8, scores);
        scores.clear();

        assertEquals(List.of("wait_here", "look"), List.copyOf(classification.scores().keySet()));
        assertEquals(0.8, classification.scores().get("look"));
        assertThrows(UnsupportedOperationException.class,
                () -> classification.scores().put("look", 0.1));
    }

    @Test
    void rejectsInvalidScoreValues() {
        for (Double score : new Double[] {
                null, Double.NaN, Double.POSITIVE_INFINITY, -0.01, 1.01
        }) {
            var scores = new LinkedHashMap<String, Double>();
            scores.put("look", score);

            assertThrows(IllegalArgumentException.class,
                    () -> new IntentClassification("look", 0.8, scores));
        }
    }

    @Test
    void rejectsUnknownCandidateAndScoreKeysAgainstRequest() {
        var request = new IntentClassificationRequest("Look", List.of(LOOK, WAIT));

        assertThrows(IllegalArgumentException.class,
                () -> request.validateClassification(
                        new IntentClassification("open_door", 0.8, Map.of())));
        assertThrows(IllegalArgumentException.class,
                () -> request.validateClassification(
                        new IntentClassification("look", 0.8, Map.of("open_door", 0.2))));

        assertDoesNotThrow(() -> request.validateClassification(
                new IntentClassification("look", 0.8, Map.of("look", 0.8))));
        assertDoesNotThrow(() -> request.validateClassification(
                new IntentClassification(IntentClassificationRequest.NO_MATCH_TOKEN, 0.8, Map.of())));
    }

    @Test
    void matchedResolutionRequiresSelectedIntent() {
        assertThrows(IllegalArgumentException.class,
                () -> new IntentSelectionResult(
                        MATCHED,
                        Optional.empty(),
                        Optional.of(0.90),
                        Optional.empty()));
    }

    @Test
    void clarificationCannotExposeSelectedIntent() {
        assertThrows(IllegalArgumentException.class,
                () -> new IntentSelectionResult(
                        NEEDS_CLARIFICATION,
                        Optional.of(LOOK),
                        Optional.of(0.50),
                        Optional.empty()));
    }

    @Test
    void noMatchCannotExposeSelectedIntent() {
        assertThrows(IllegalArgumentException.class,
                () -> new IntentSelectionResult(
                        NO_MATCH,
                        Optional.of(LOOK),
                        Optional.of(0.99),
                        Optional.empty()));
    }
}