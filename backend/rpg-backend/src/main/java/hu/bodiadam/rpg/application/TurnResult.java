package hu.bodiadam.rpg.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record TurnResult(
        List<String> outputs,
        List<AvailableIntentResult> availableIntents,
        String currentSceneName,
        Map<String, Integer> inventory,
        boolean finished) {

    public TurnResult {
        outputs = List.copyOf(outputs);
        availableIntents = List.copyOf(availableIntents);
        inventory = Collections.unmodifiableMap(new LinkedHashMap<>(inventory));
    }
}