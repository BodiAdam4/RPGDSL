package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.runtime.GameState;
import java.util.List;

public record EngineResult(
        GameState state,
        List<String> outputs,
        List<IntentDefinition> availableIntents,
        boolean finished) {

    public EngineResult {
        if (state == null) {
            throw new IllegalArgumentException("EngineResult state must not be null");
        }

        if (outputs == null) {
            throw new IllegalArgumentException("EngineResult outputs must not be null");
        }

        for (String output : outputs) {
            if (output == null) {
                throw new IllegalArgumentException("EngineResult outputs must not contain null");
            }
        }

        if (availableIntents == null) {
            throw new IllegalArgumentException("EngineResult availableIntents must not be null");
        }

        for (IntentDefinition intent : availableIntents) {
            if (intent == null) {
                throw new IllegalArgumentException("EngineResult availableIntents must not contain null");
            }
        }

        if (finished != state.finished()) {
            throw new IllegalArgumentException("EngineResult finished must match state.finished");
        }

        if (finished && !availableIntents.isEmpty()) {
            throw new IllegalArgumentException("Finished EngineResult must not have available intents");
        }

        outputs = List.copyOf(outputs);
        availableIntents = List.copyOf(availableIntents);
    }
}