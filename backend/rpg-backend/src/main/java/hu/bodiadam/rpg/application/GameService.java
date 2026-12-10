package hu.bodiadam.rpg.application;

import hu.bodiadam.rpg.api.DslValidationService;
import hu.bodiadam.rpg.application.intent.IntentClassificationRequest;
import hu.bodiadam.rpg.application.intent.IntentOption;
import hu.bodiadam.rpg.application.intent.IntentSelectionResult;
import hu.bodiadam.rpg.application.intent.IntentSelectionService;
import hu.bodiadam.rpg.dsl.model.scene.SceneDefinition;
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

    @NonNull
    private final IntentSelectionService intentSelectionService;

    private final GameNarrator gameNarrator;

    private static final String CLARIFICATION_OUTPUT = "Sajnos ezt nem értettem. Kérlek, nézd meg a „Mit tehetek?” gombbal a rendelkezésre álló lehetőségeket, majd fogalmazd meg újra, mit szeretnél tenni!";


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

        var narratedOutputs = gameNarrator.narrate(definition, state, state, engineResult.outputs());

        return new StartGameResult(
                id,
                narratedOutputs,
                availableIntents,
                state.currentSceneName(),
                state.inventory(),
                engineResult.finished(),
                outcome.diagnostics());
    }

    public TurnResult submitTurn(UUID sessionId, String message) {
        if (sessionId == null) throw new IllegalArgumentException("sessionId must not be null");
        if (message == null || message.isBlank()) throw new IllegalArgumentException("Message must not be null or blank");

        var snapshot = readSession(sessionId);
        if (snapshot.state().finished()) throw new GameApplicationException(GameErrorCode.SESSION_FINISHED, "Session is finished: " + snapshot.id(), List.of());

        var scene = resolveCurrentScene(snapshot);
        var options = scene.intents().stream()
                .map(intent -> new IntentOption(intent.name(), intent.description())).toList();

        if (options.isEmpty()) {
            throw new IllegalStateException("Non-terminal scene has no available intents: " + scene.name());
        }

        var presentCharacterNames = scene.presentActors().stream()
                .map(actorRef -> actorRef.name())
                .toList();

        var request = new IntentClassificationRequest(
                message, options, presentCharacterNames);

        var selection = intentSelectionService.select(request);

        if (selection.status() != IntentSelectionResult.Status.MATCHED) {
            return clarification(readSession(sessionId), TurnResult.Status.CLARIFICATION);
        }

        return commitIntent(sessionId, selection.selectedIntent().orElseThrow().name(), scene.name());
    }

    public TurnResult executeIntent(UUID sessionId, String intentName) {
        if (sessionId == null) throw new IllegalArgumentException("sessionId must not be null");
        if (intentName == null || intentName.isBlank()) throw new IllegalArgumentException("Intent name must not be null or blank");
        return commitIntent(sessionId, intentName, null);
    }

    private TurnResult commitIntent(UUID sessionId, String intentName, String expectedSceneName) {
        var engineResult = new AtomicReference<EngineResult>();
        var previousSession = new AtomicReference<GameSession>();
        var updaterEntered = new AtomicBoolean();
        GameSession committed;

        try {
            committed = sessionStore.update(sessionId, session -> {
                updaterEntered.set(true);

                if (expectedSceneName != null && !expectedSceneName.equals(session.state().currentSceneName())) {
                    return session;
                }

                if (session.state().finished()) throw new GameApplicationException(GameErrorCode.SESSION_FINISHED, "Session is finished: " + session.id(), List.of());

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
                previousSession.set(session);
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
        if (result == null) {
            return clarification(readSession(sessionId), TurnResult.Status.STALE_CONTEXT);
        }

        var state = committed.state();
        var narratedOutputs = gameNarrator.narrate(
                committed.definition(),
                previousSession.get().state(),
                state,
                result.outputs());

        return new TurnResult(
                TurnResult.Status.EXECUTED,
                narratedOutputs,
                toAvailableIntents(result),
                state.currentSceneName(),
                state.inventory(),
                state.finished());
    }

    private GameSession readSession(UUID sessionId) {
        return sessionStore.findById(sessionId)
                .orElseThrow(() ->  new GameApplicationException(GameErrorCode.SESSION_NOT_FOUND, "Session not found: " + sessionId, List.of()));
    }

    private static SceneDefinition resolveCurrentScene(GameSession session) {
        var state = session.state();
        var matchingScenes = session.definition().world().scenes().stream()
                .filter(scene -> state.currentSceneName().equals(scene.name()))
                .toList();

        if (matchingScenes.size() != 1) {
            throw new IllegalStateException("Expected exactly one current scene: " + state.currentSceneName());
        }

        var scene = matchingScenes.getFirst();
        if (scene.endScene() != state.finished()) {
            throw new IllegalStateException("Finished flag disagrees with current scene: " + scene.name());
        }

        return scene;
    }

    private static TurnResult clarification(GameSession session, TurnResult.Status status) {
        var state = session.state();
        var scene = resolveCurrentScene(session);

        List<AvailableIntentResult> availableIntents = state.finished() ?
                List.of()
                :
                scene.intents().stream().map(intent -> new AvailableIntentResult(intent.name(), intent.description())).toList();

        return new TurnResult(
                status,
                List.of(CLARIFICATION_OUTPUT),
                availableIntents,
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