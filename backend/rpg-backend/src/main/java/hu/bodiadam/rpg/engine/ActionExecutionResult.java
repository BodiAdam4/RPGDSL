package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.runtime.GameState;

import java.util.List;

public record ActionExecutionResult(GameState state, List<String> outputs) {

    public ActionExecutionResult {
        if (state == null) {
            throw new IllegalArgumentException("ActionExecutionResult state must not be null");
        }

        if (outputs == null) {
            throw new IllegalArgumentException("ActionExecutionResult outputs must not be null");
        }

        for (String output : outputs) {
            if (output == null) {
                throw new IllegalArgumentException("ActionExecutionResult outputs must not contain null");
            }
        }

        outputs = List.copyOf(outputs);
    }
}