package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.dsl.model.intent.IntentHandler;
import hu.bodiadam.rpg.dsl.model.scene.SceneDefinition;
import hu.bodiadam.rpg.runtime.GameState;
import hu.bodiadam.rpg.runtime.GameStateFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GameEngine {

    @NonNull
    private final GameStateFactory gameStateFactory;

    @NonNull
    private final ActionExecutor actionExecutor;

    @NonNull
    private final ConditionEvaluator conditionEvaluator;

    @NonNull
    private final RandomGenerator randomGenerator;

    public EngineResult start(GameDefinition definition) {
        if (definition == null) {
            throw new IllegalArgumentException("definition must not be null");
        }

        var initialState = gameStateFactory.create(definition);

        var initialScene = resolveCurrentScene(definition, initialState);

        var scenes = definition.world().scenes();

        if (scenes.isEmpty()) {
            throw new IllegalStateException("Game definition must contain at least one scene");
        }

        if (!initialScene.name().equals(scenes.get(0).name())) {
            throw new IllegalStateException("Initial state must point to the first world scene: " + scenes.get(0).name());
        }

        var startResult = actionExecutor.executeStartActions(definition.start().actions(), definition, initialState);

        var enterResult = actionExecutor.executeAll(initialScene.onEnterActions(), definition, startResult.state(), Map.of());

        var outputs = new ArrayList<String>();
        outputs.addAll(startResult.outputs());
        outputs.addAll(enterResult.outputs());

        var finalState = enterResult.state();

        var finalScene = resolveCurrentScene(definition, finalState);

        return new EngineResult(finalState, outputs,
                finalState.finished() ? List.of() : finalScene.intents(),
                finalState.finished());
    }

    public EngineResult executeIntent(GameDefinition definition, GameState state, String intentName) {

        if (definition == null) {
            throw new IllegalArgumentException("definition must not be null");
        }

        if (state == null) {
            throw new IllegalArgumentException("state must not be null");
        }

        if (intentName == null || intentName.isBlank()) {
            throw new IllegalArgumentException("intentName must not be null or blank");
        }

        var currentScene = resolveCurrentScene(definition, state);

        if (state.finished()) {
            throw new IllegalStateException("Cannot execute intent in terminal scene: " + currentScene.name());
        }

        var intent = resolveIntent(currentScene, intentName);
        var handler = resolveIntentHandler(currentScene, intent.name());
        int chance = handler.chance();

        if (chance < 0 || chance > 100) {
            throw new IllegalArgumentException("Intent '" + handler.intentName() + "' chance must be between 0 and 100: " + chance);
        }

        boolean successful = true;

        if (handler.requires().isPresent()) {
            successful = conditionEvaluator.evaluate(handler.requires().get(), definition, state, Map.of());
        }

        if (successful) {
            successful = passesChance(chance);
        }

        var actions = successful ? handler.successActions() : handler.failActions();

        var actionResult = actionExecutor.executeAll(actions, definition, state, Map.of());

        var finalState = actionResult.state();

        var finalScene = resolveCurrentScene(definition, finalState);

        return new EngineResult(finalState, actionResult.outputs(),
                finalState.finished() ? List.of() : finalScene.intents(),
                finalState.finished());
    }


    private SceneDefinition resolveCurrentScene(GameDefinition definition, GameState state) {

        var matches = definition.world().scenes().stream()
                .filter(scene -> state.currentSceneName().equals(scene.name()))
                .toList();

        if (matches.isEmpty()) {
            throw new IllegalStateException("Unknown current scene: " + state.currentSceneName());
        }

        if (matches.size() > 1) {
            throw new IllegalStateException("Ambiguous current scene: " + state.currentSceneName());
        }

        var scene = matches.get(0);

        if (scene.endScene() != state.finished()) {
            throw new IllegalStateException("Finished flag disagrees with current scene: " + scene.name());
        }

        return scene;
    }

    private IntentDefinition resolveIntent(SceneDefinition scene, String intentName) {

        var matches = scene.intents().stream()
                .filter(intent -> intentName.equals(intent.name()))
                .toList();

        if (matches.isEmpty()) {
            throw new IllegalArgumentException("Unknown intent '" + intentName + "' in current scene '" + scene.name() + "'");
        }

        if (matches.size() > 1) {
            throw new IllegalStateException("Ambiguous intent '" + intentName + "' in scene '" + scene.name() + "'");
        }

        return matches.get(0);
    }

    private IntentHandler resolveIntentHandler(SceneDefinition scene, String intentName) {

        var matches = scene.intentHandlers().stream()
                .filter(handler -> intentName.equals(handler.intentName()))
                .toList();

        if (matches.isEmpty()) {
            throw new IllegalStateException("Missing handler for intent '" + intentName + "' in scene '" + scene.name() + "'");
        }

        if (matches.size() > 1) {
            throw new IllegalStateException("Ambiguous handler for intent '" + intentName + "' in scene '" + scene.name() + "'");
        }

        return matches.get(0);
    }

    private boolean passesChance(int chance) {
        if (chance == 0) {
            return false;
        }

        if (chance == 100) {
            return true;
        }

        return randomGenerator.nextInt(100) < chance;
    }
}