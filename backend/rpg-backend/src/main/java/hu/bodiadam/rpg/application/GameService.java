package hu.bodiadam.rpg.application;

import hu.bodiadam.rpg.api.DslValidationService;
import hu.bodiadam.rpg.engine.EngineResult;
import hu.bodiadam.rpg.engine.GameEngine;
import hu.bodiadam.rpg.runtime.GameSession;
import hu.bodiadam.rpg.runtime.GameSessionStore;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GameService {

    @NonNull
    private final DslValidationService validationService;

    @NonNull
    private final GameEngine gameEngine;

    @NonNull
    private final GameSessionStore sessionStore;

    public StartGameResult start(String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source must not be null or blank");
        }

        var outcome = validationService.validate(source);
        if (outcome.hasErrors()) {
            throw new GameApplicationException(GameErrorCode.INVALID_DSL, "DSL validation failed", outcome.diagnostics());
        }

        var definition = outcome.definition();

        if (definition == null) {
            throw new IllegalStateException("Validation returned no definition and no errors");
        }
        var engineResult = gameEngine.start(definition);
        var state = engineResult.state();

        var id = UUID.randomUUID();
        sessionStore.create(new GameSession(id, definition, state));

        var availableIntents = engineResult.availableIntents().stream()
                .map(intent -> new AvailableIntentResult(intent.name(), intent.description()))
                .toList();

        return new StartGameResult(
                id,
                engineResult.outputs(),
                availableIntents,
                state.currentSceneName(),
                state.inventory(),
                engineResult.finished(),
                outcome.diagnostics());
    }

    public TurnResult submitTurn(UUID sessionId, String message) {
        return executeIntent(sessionId, message);
    }

    public TurnResult executeIntent(UUID sessionId, String intentName) {
        if (sessionId == null) {
            throw new IllegalArgumentException("sessionId must not be null");
        }
        if (intentName == null || intentName.isBlank()) {
            throw new IllegalArgumentException("intentName must not be null or blank");
        }

        var engineResult = new AtomicReference<EngineResult>();
        var updaterEntered = new AtomicBoolean();
        GameSession committed;

        try {
            committed = sessionStore.update(sessionId, session -> {
                updaterEntered.set(true);

                if (session.state().finished()) {
                    throw new GameApplicationException(
                            GameErrorCode.SESSION_FINISHED,
                            "Session is finished: " + sessionId,
                            List.of());
                }

                EngineResult result;
                try {
                    result = gameEngine.executeIntent(session.definition(), session.state(), intentName);
                } catch (IllegalArgumentException exception) {
                    if (!isUnknownCurrentSceneIntent(session, intentName)) {
                        throw exception;
                    }
                    throw new GameApplicationException(GameErrorCode.UNKNOWN_INTENT, "Unknown intent: " + intentName, List.of());
                }

                var updated = new GameSession(session.id(), session.definition(), result.state());
                engineResult.set(result);
                return updated;
            });
        } catch (NoSuchElementException exception) {
            if (updaterEntered.get()) {
                throw exception;
            }
            throw new GameApplicationException(GameErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId, List.of());
        }

        var result = engineResult.get();
        var state = committed.state();

        return new TurnResult(
                result.outputs(),
                toAvailableIntents(result),
                state.currentSceneName(),
                state.inventory(),
                state.finished());
    }

    private static boolean isUnknownCurrentSceneIntent(GameSession session, String intentName) {

        var currentScenes = session.definition().world().scenes().stream().filter(scene -> session.state().currentSceneName().equals(scene.name())).toList();

        if (currentScenes.size() != 1 || currentScenes.getFirst().endScene()) {
            return false;
        }

        return currentScenes.getFirst().intents().stream().noneMatch(intent -> intentName.equals(intent.name()));
    }

    private static List<AvailableIntentResult> toAvailableIntents(EngineResult result) {
        return result.availableIntents().stream()
                .map(intent -> new AvailableIntentResult(intent.name(), intent.description()))
                .toList();
    }
}