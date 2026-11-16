package hu.bodiadam.rpg.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record TurnResult(
        Status status,
        List<String> outputs,
        List<AvailableIntentResult> availableIntents,
        String currentSceneName,
        Map<String, Integer> inventory,
        boolean finished) {


    public enum Status {
        EXECUTED,
        CLARIFICATION,
        STALE_CONTEXT
    }

    public TurnResult {
        outputs = List.copyOf(outputs);
        availableIntents = List.copyOf(availableIntents);
        inventory = Collections.unmodifiableMap(new LinkedHashMap<>(inventory));
    }
}