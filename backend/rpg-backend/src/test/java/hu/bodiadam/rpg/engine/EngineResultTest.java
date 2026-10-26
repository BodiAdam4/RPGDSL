package hu.bodiadam.rpg.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.runtime.GameState;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EngineResultTest {

    private final GameState state = new GameState(
            "entrance",
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            false);

    private final IntentDefinition look =
            new IntentDefinition("look", "Look around.");

    private final IntentDefinition leave =
            new IntentDefinition("leave", "Leave the room.");

    @Test
    void copiesOutputsAndAvailableIntentsImmutably() {
        var outputs = new ArrayList<>(List.of("First."));
        var intents = new ArrayList<>(List.of(look));

        var result = new EngineResult(
                state, outputs, intents, false);

        outputs.set(0, "Changed.");
        outputs.add("Second.");

        intents.set(0, leave);
        intents.add(look);

        assertEquals(List.of("First."), result.outputs());
        assertEquals(List.of(look), result.availableIntents());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().add("Another."));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().set(0, "Changed."));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.availableIntents().add(leave));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.availableIntents().set(0, leave));
    }

    @Test
    void preservesOutputAndIntentDeclarationOrder() {
        var result = new EngineResult(
                state,
                List.of("Second.", "First.", "Third."),
                List.of(leave, look),
                false);

        assertEquals(
                List.of("Second.", "First.", "Third."),
                result.outputs());

        assertEquals(
                List.of(leave, look),
                result.availableIntents());
    }

    @Test
    void rejectsNullState() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        null, List.of(), List.of(), false));
    }

    @Test
    void rejectsNullOrNullContainingOutputs() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        state, null, List.of(), false));

        var outputs = new ArrayList<String>();
        outputs.add("First.");
        outputs.add(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        state, outputs, List.of(), false));
    }

    @Test
    void rejectsNullOrNullContainingAvailableIntents() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        state, List.of(), null, false));

        var intents = new ArrayList<IntentDefinition>();
        intents.add(look);
        intents.add(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        state, List.of(), intents, false));
    }

    @Test
    void rejectsFinishedFlagThatDisagreesWithState() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        state, List.of(), List.of(), true));

        var finishedState = new GameState(
                "ending",
                Map.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                true);

        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        finishedState,
                        List.of(),
                        List.of(),
                        false));
    }

    @Test
    void rejectsAvailableIntentsForFinishedResult() {
        var finishedState = new GameState(
                "ending",
                Map.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                true);

        assertThrows(
                IllegalArgumentException.class,
                () -> new EngineResult(
                        finishedState,
                        List.of(),
                        List.of(look),
                        true));
    }
}