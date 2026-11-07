package hu.bodiadam.rpg.application;

import hu.bodiadam.rpg.dsl.validation.Diagnostic;

import java.util.*;

public record StartGameResult(
        UUID sessionId,
        List<String> outputs,
        List<AvailableIntentResult> availableIntents,
        String currentSceneName,
        Map<String, Integer> inventory,
        boolean finished,
        List<Diagnostic> diagnostics) {

    public StartGameResult {
        outputs = List.copyOf(outputs);
        availableIntents = List.copyOf(availableIntents);
        inventory = Collections.unmodifiableMap(new LinkedHashMap<>(inventory));
        diagnostics = List.copyOf(diagnostics);
    }
}