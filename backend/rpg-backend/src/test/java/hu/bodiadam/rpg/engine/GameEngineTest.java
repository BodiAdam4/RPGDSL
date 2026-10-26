package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.dsl.model.intent.IntentHandler;
import hu.bodiadam.rpg.dsl.model.scene.SceneDefinition;
import hu.bodiadam.rpg.dsl.model.scene.World;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.runtime.GameState;
import hu.bodiadam.rpg.runtime.GameStateFactory;

import java.util.*;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameEngineTest {

    private final DslParserFacade parser = new DslParserFacade();

    private final ExpressionEvaluator expressionEvaluator =
            new ExpressionEvaluator();

    private final ConditionEvaluator conditionEvaluator =
            new ConditionEvaluator(expressionEvaluator);

    private final NoRollRandom random = new NoRollRandom();

    private final ActionExecutor actionExecutor = new ActionExecutor(
            expressionEvaluator,
            conditionEvaluator,
            random);

    private final GameStateFactory stateFactory =
            new GameStateFactory();

    private final GameEngine engine = new GameEngine(
            stateFactory,
            actionExecutor,
            conditionEvaluator,
            random);

    @Test
    void startExecutesStartActionsThenInitialSceneEnterAndReturnsAvailableIntents() {
        String source = """
                vars {
                    hp: 7
                }
                items {
                    stackable item GoldCoin {
                        description: "Coin"
                        value: 1
                    }
                }
                start {
                    add 2 to hp
                    give 2 GoldCoin
                    narrate "Start."
                }
                world { scenes {
                    scene entrance {
                        description: "Entrance description"
                        on enter {
                            multiply hp by 3
                            narrate "Enter."
                        }
                        intents {
                            intent wait {
                                description: "Wait here."
                            }
                            intent look {
                                description: "Look around."
                            }
                        }
                        on wait chance 100 {
                            success {}
                            fail {}
                        }
                        on look chance 100 {
                            success {}
                            fail {}
                        }
                    }
                } }
                """;

        var definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);
        var initialState = stateFactory.create(definition);

        var result = engine.start(definition);

        var expectedState = new GameState(
                "entrance",
                Map.of("hp", 27),
                Map.of("GoldCoin", 2),
                initialState.itemStates(),
                initialState.actorStates(),
                false);

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Start.", "Enter."), result.outputs());

        assertEquals(
                definition.world().scenes().get(0).intents(),
                result.availableIntents());

        assertEquals(
                List.of("wait", "look"),
                result.availableIntents().stream()
                        .map(intent -> intent.name())
                        .toList());

        assertFalse(result.finished());
        assertEquals(result.state().finished(), result.finished());
        assertEquals(definitionSnapshot, definition);

        assertEquals(
                stateFactory.create(definition),
                initialState);

        assertEquals(0, random.calls());
    }

    @Test
    void executeIntentRunsSelectedSuccessBranchAndReturnsUpdatedEngineResult() {
        String source = """
                vars {
                    hp: 7
                    status: "ready"
                }
                world { scenes {
                    scene entrance {
                        description: "Entrance description"
                        intents {
                            intent train {
                                description: "Train."
                            }
                        }
                        on train chance 100 {
                            requires {
                                hp is at least 7
                            }
                            success {
                                add 3 to hp
                                multiply hp by 2
                                narrate "Trained."
                            }
                            fail {
                                subtract 100 from hp
                                narrate "Failed."
                            }
                        }
                    }
                } }
                """;

        GameDefinition definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "train");

        var expectedState = new GameState(
                "entrance",
                Map.of(
                        "hp", 20,
                        "status", "ready"),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                false);

        assertNotSame(original, result.state());
        assertEquals(expectedState, result.state());
        assertEquals(List.of("Trained."), result.outputs());

        assertEquals(
                definition.world().scenes().get(0).intents(),
                result.availableIntents());

        assertFalse(result.finished());
        assertEquals(result.state().finished(), result.finished());

        assertEquals(originalSnapshot, original);
        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    @Test
    void startFailureDoesNotRunInitialSceneEnter() {
        String source = """
            vars {
                hp: 7
            }
            start {
                narrate "Partial start output."
                divide hp by 0
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on enter {
                        random 50 {
                            narrate "Enter executed."
                        }
                    }
                }
            } }
            """;

        var definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> engine.start(definition));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(0, random.calls());
        assertEquals(definitionSnapshot, definition);
    }

    @Test
    void startExecutesActionsBeforeInitialSceneEnter() {
        var definition = startDefinition(
                "add 2 to hp",
                "multiply hp by 3",
                false);

        var result = engine.start(definition);

        assertEquals(27, result.state().variables().get("hp"));
        assertTrue(result.outputs().isEmpty());
        assertFalse(result.finished());
        assertEquals(0, random.calls());
    }

    @Test
    void startPassesUpdatedStateIntoInitialSceneEnter() {
        var definition = startDefinition(
                "give 3 GoldCoin",
                "add GoldCoin.count to hp",
                false);

        var result = engine.start(definition);

        assertEquals(10, result.state().variables().get("hp"));

        assertEquals(
                Map.of("GoldCoin", 3),
                result.state().inventory());

        assertTrue(result.outputs().isEmpty());
        assertEquals(0, random.calls());
    }

    @Test
    void startCombinesOutputsInStartThenEnterOrder() {
        var definition = startDefinition(
                """
                narrate "Start first."
                narrate "Start second."
                """,
                """
                narrate "Enter first."
                narrate "Enter second."
                """,
                false);

        var result = engine.start(definition);

        assertEquals(
                List.of(
                        "Start first.",
                        "Start second.",
                        "Enter first.",
                        "Enter second."),
                result.outputs());

        assertEquals(7, result.state().variables().get("hp"));
        assertEquals(0, random.calls());
    }

    @Test
    void startWithEmptyActionsAndEmptyEnterIsValid() {
        var definition = startDefinition("", "", false);
        var expectedState = stateFactory.create(definition);

        var result = engine.start(definition);

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertTrue(result.availableIntents().isEmpty());
        assertFalse(result.finished());
        assertEquals(0, random.calls());
    }

    @Test
    void startDoesNotEmitSceneDescriptionAutomatically() {
        var definition = startDefinition(
                "narrate \"Explicit start.\"",
                "narrate \"Explicit enter.\"",
                false);

        var result = engine.start(definition);

        assertEquals(
                List.of("Explicit start.", "Explicit enter."),
                result.outputs());

        assertEquals(0, random.calls());
    }

    @Test
    void startRunsTerminalSceneEnterButReturnsNoAvailableIntents() {
        var definition = startDefinition(
                "add 2 to hp",
                """
                multiply hp by 3
                narrate "Terminal enter."
                """,
                true);

        var result = engine.start(definition);

        assertEquals("entrance", result.state().currentSceneName());
        assertEquals(27, result.state().variables().get("hp"));
        assertTrue(result.state().finished());
        assertTrue(result.finished());

        assertEquals(
                List.of("Terminal enter."),
                result.outputs());

        assertTrue(result.availableIntents().isEmpty());
        assertEquals(0, random.calls());
    }

    @Test
    void initialEnterFailureDoesNotPublishPartialStartResult() {
        var definition = startDefinition(
                """
                add 2 to hp
                narrate "Partial start output."
                """,
                """
                multiply hp by 3
                narrate "Partial enter output."
                divide hp by 0
                """,
                false);

        var definitionSnapshot = startDefinition(
                """
                add 2 to hp
                narrate "Partial start output."
                """,
                """
                multiply hp by 3
                narrate "Partial enter output."
                divide hp by 0
                """,
                false);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> engine.start(definition));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    @Test
    void startDoesNotMutateDefinitionOrIntermediateState() {
        class RecordingFactory extends GameStateFactory {
            private int calls;
            private GameState createdState;
            private GameState createdSnapshot;

            @Override
            public GameState create(GameDefinition definition) {
                calls++;
                createdState = super.create(definition);

                createdSnapshot = new GameState(
                        createdState.currentSceneName(),
                        createdState.variables(),
                        createdState.inventory(),
                        createdState.itemStates(),
                        createdState.actorStates(),
                        createdState.finished());

                return createdState;
            }
        }

        class RecordingExecutor extends ActionExecutor {
            private final List<GameState> inputStates =
                    new java.util.ArrayList<>();

            private final List<GameState> inputSnapshots =
                    new java.util.ArrayList<>();

            private final List<ActionExecutionResult> results =
                    new java.util.ArrayList<>();

            RecordingExecutor() {
                super(
                        expressionEvaluator,
                        conditionEvaluator,
                        random);
            }

            @Override
            ActionExecutionResult executeStartActions(
                    List<hu.bodiadam.rpg.dsl.model.action.GameAction> actions,
                    GameDefinition definition,
                    GameState state) {

                inputStates.add(state);

                inputSnapshots.add(new GameState(
                        state.currentSceneName(),
                        state.variables(),
                        state.inventory(),
                        state.itemStates(),
                        state.actorStates(),
                        state.finished()));

                var result = super.executeStartActions(
                        actions,
                        definition,
                        state);

                results.add(result);
                return result;
            }

            @Override
            public ActionExecutionResult executeAll(
                    List<hu.bodiadam.rpg.dsl.model.action.GameAction> actions,
                    GameDefinition definition,
                    GameState state,
                    Map<String, Object> ruleParameters) {

                inputStates.add(state);

                inputSnapshots.add(new GameState(
                        state.currentSceneName(),
                        state.variables(),
                        state.inventory(),
                        state.itemStates(),
                        state.actorStates(),
                        state.finished()));

                var result = super.executeAll(
                        actions,
                        definition,
                        state,
                        ruleParameters);

                results.add(result);
                return result;
            }
        }

        var factory = new RecordingFactory();
        var executor = new RecordingExecutor();

        var engine = new GameEngine(
                factory,
                executor,
                conditionEvaluator,
                random);

        var definition = startDefinition(
                "add 2 to hp",
                "multiply hp by 3",
                false);

        var definitionSnapshot = startDefinition(
                "add 2 to hp",
                "multiply hp by 3",
                false);

        var result = engine.start(definition);

        assertEquals(1, factory.calls);
        assertEquals(factory.createdSnapshot, factory.createdState);
        assertEquals(7, factory.createdState.variables().get("hp"));

        assertEquals(2, executor.inputStates.size());
        assertEquals(2, executor.results.size());

        assertSame(
                factory.createdState,
                executor.inputStates.get(0));

        assertSame(
                executor.results.get(0).state(),
                executor.inputStates.get(1));

        assertEquals(
                9,
                executor.inputStates.get(1).variables().get("hp"));

        for (int index = 0; index < executor.inputStates.size(); index++) {
            assertEquals(
                    executor.inputSnapshots.get(index),
                    executor.inputStates.get(index));
        }

        assertEquals(27, result.state().variables().get("hp"));
        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    private static final class NoRollRandom extends Random {

        private int calls;

        @Override
        public int nextInt(int bound) {
            calls++;

            throw new AssertionError(
                    "These engine tests must not request a random roll");
        }

        private int calls() {
            return calls;
        }
    }

    private GameDefinition startDefinition(
            String startActions,
            String enterActions,
            boolean terminal) {

        return parser.parse("""
            vars {
                hp: 7
                status: "ready"
            }
            items {
                stackable item GoldCoin {
                    description: "Coin"
                    value: 1
                }
            }
            start {
                %s
            }
            world { scenes {
                scene entrance {
                    description: "Description must not become output."
                    %s
                    on enter {
                        %s
                    }
                }
            } }
            """.formatted(
                startActions,
                terminal ? "end scene" : "",
                enterActions));
    }

    @Test
    void startRejectsDirectSceneTransitionBeforeLifecycleSideEffects() {
        String source = """
            vars {
                hp: 7
            }
            start {
                add 2 to hp
                narrate "Partial start output."
                go to hall
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        divide hp by 0
                    }
                }
                scene hall {
                    description: "Hall"
                    on enter {
                        random 50 {
                            narrate "Enter executed."
                        }
                    }
                }
            } }
            """;

        var definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> engine.start(definition));

        assertEquals(
                "Scene transition is not allowed in start: hall",
                exception.getMessage());

        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    @Test
    void startRejectsRandomNestedSceneTransition() {
        var definition = startTransitionDefinition(
                """
                narrate "Partial start output."
                random 100 {
                    go to hall
                }
                """,
                "");

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> engine.start(definition));

        assertEquals(
                "Scene transition is not allowed in start: hall",
                exception.getMessage());

        assertEquals(0, random.calls());
    }

    @Test
    void startRejectsRuleNestedSceneTransition() {
        String source = """
            vars {
                hp: 7
            }
            rules {
                rule travel chance 100 {
                    success {
                        add 2 to hp
                        narrate "Partial rule output."
                        go to hall
                    }
                    fail {}
                }
            }
            start {
                use travel
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        divide hp by 0
                    }
                }
                scene hall {
                    description: "Hall"
                }
            } }
            """;

        var definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> engine.start(definition));

        assertEquals(
                "Scene transition is not allowed in start: hall",
                exception.getMessage());

        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    @Test
    void initialSceneEnterMayPerformOneSceneTransition() {
        var definition = startTransitionDefinition(
                "narrate \"Start.\"",
                """
                narrate "Initial enter before."
                go to hall
                narrate "Initial enter after."
                """);

        var initialState = stateFactory.create(definition);
        var initialSnapshot = stateFactory.create(definition);

        var result = engine.start(definition);

        var expectedState = new GameState(
                "hall",
                Map.of("hp", 10),
                initialState.inventory(),
                initialState.itemStates(),
                initialState.actorStates(),
                false);

        assertEquals(expectedState, result.state());

        assertEquals(
                List.of(
                        "Start.",
                        "Initial enter before.",
                        "Entrance exit.",
                        "Hall enter.",
                        "Initial enter after."),
                result.outputs());

        assertEquals(
                definition.world().scenes().get(1).intents(),
                result.availableIntents());

        assertEquals(
                List.of("wait"),
                result.availableIntents().stream()
                        .map(intent -> intent.name())
                        .toList());

        assertFalse(result.finished());
        assertEquals(initialSnapshot, initialState);
        assertEquals(0, random.calls());
    }

    @Test
    void initialSceneEnterStillRejectsSecondTransition() {
        var definition = startTransitionDefinition(
                "narrate \"Start.\"",
                """
                go to hall
                go to entrance
                """);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> engine.start(definition));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(0, random.calls());
    }

    private GameDefinition startTransitionDefinition(
            String startActions,
            String initialEnterActions) {

        return parser.parse("""
            vars {
                hp: 7
            }
            start {
                %s
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        narrate "Entrance exit."
                    }
                    on enter {
                        %s
                    }
                }
                scene hall {
                    description: "Hall"
                    on enter {
                        add 3 to hp
                        narrate "Hall enter."
                    }
                    intents {
                        intent wait {
                            description: "Wait here."
                        }
                    }
                    on wait chance 100 {
                        success {}
                        fail {}
                    }
                }
            } }
            """.formatted(
                startActions,
                initialEnterActions));
    }

    @Test
    void rejectsNullOrBlankIntentName() {
        var definition = startDefinition("", "", false);
        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        for (String intentName : new String[] {
                null, "", " ", "\t\n"
        }) {
            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> engine.executeIntent(
                            definition,
                            original,
                            intentName));

            assertEquals(
                    "intentName must not be null or blank",
                    exception.getMessage());

            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void rejectsIntentWhenCurrentSceneIsUnknown() {
        var definition = intentLookupDefinition();
        var initial = stateFactory.create(definition);

        var original = new GameState(
                "missingScene",
                initial.variables(),
                initial.inventory(),
                initial.itemStates(),
                initial.actorStates(),
                false);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Unknown current scene: missingScene");
    }

    @Test
    void rejectsAmbiguousCurrentScene() {
        var baseDefinition = intentLookupDefinition();
        var entrance = baseDefinition.world().scenes().get(0);
        var hall = baseDefinition.world().scenes().get(1);

        var definition = lookupDefinitionWithScenes(
                baseDefinition,
                List.of(entrance, entrance, hall));

        var original = stateFactory.create(baseDefinition);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Ambiguous current scene: entrance");
    }

    @Test
    void rejectsFinishedFlagThatDisagreesWithScene() {
        for (boolean terminal : new boolean[] {false, true}) {
            var definition = parser.parse("""
                vars {
                    hp: 7
                }
                world { scenes {
                    scene entrance {
                        description: "Entrance"
                        %s
                        intents {
                            intent look {
                                description: "Look around."
                            }
                        }
                        on look chance 100 {
                            success {}
                            fail {}
                        }
                    }
                } }
                """.formatted(terminal ? "end scene" : ""));

            var initial = stateFactory.create(definition);

            var original = new GameState(
                    initial.currentSceneName(),
                    initial.variables(),
                    initial.inventory(),
                    initial.itemStates(),
                    initial.actorStates(),
                    !terminal);

            assertIntentLookupFailure(
                    IllegalStateException.class,
                    definition,
                    original,
                    "look",
                    "Finished flag disagrees with current scene: entrance");
        }
    }

    @Test
    void rejectsIntentInTerminalStateBeforeLookupOrRandomRoll() {
        var definition = parser.parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene ending {
                    description: "Ending"
                    end scene
                    intents {
                        intent look {
                            description: "Look around."
                        }
                    }
                    on look chance 50 {
                        success {
                            add 1 to hp
                        }
                        fail {}
                    }
                }
            } }
            """);

        var original = stateFactory.create(definition);

        for (String intentName : List.of("look", "missingIntent")) {
            assertIntentLookupFailure(
                    IllegalStateException.class,
                    definition,
                    original,
                    intentName,
                    "Cannot execute intent in terminal scene: ending");
        }
    }

    @Test
    void rejectsIntentNotDeclaredInCurrentScene() {
        var definition = intentLookupDefinition();
        var original = stateFactory.create(definition);

        for (String intentName : List.of("missingIntent", "travel")) {
            assertIntentLookupFailure(
                    IllegalArgumentException.class,
                    definition,
                    original,
                    intentName,
                    "Unknown intent '" + intentName
                            + "' in current scene 'entrance'");
        }
    }

    @Test
    void intentLookupIsExactAndCaseSensitive() {
        var definition = intentLookupDefinition();
        var original = stateFactory.create(definition);

        for (String intentName : List.of(
                "Look",
                "LOOK",
                "loo",
                "lookExtra",
                " look ")) {

            assertIntentLookupFailure(
                    IllegalArgumentException.class,
                    definition,
                    original,
                    intentName,
                    "Unknown intent '" + intentName
                            + "' in current scene 'entrance'");
        }
    }

    @Test
    void rejectsDuplicateProgrammaticIntentDefinition() {
        var baseDefinition = intentLookupDefinition();
        var entrance = baseDefinition.world().scenes().get(0);
        var hall = baseDefinition.world().scenes().get(1);
        var look = entrance.intents().get(0);

        var duplicateIntentScene = lookupSceneWith(
                entrance,
                List.of(look, look),
                entrance.intentHandlers());

        var definition = lookupDefinitionWithScenes(
                baseDefinition,
                List.of(duplicateIntentScene, hall));

        var original = stateFactory.create(baseDefinition);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Ambiguous intent 'look' in scene 'entrance'");
    }

    @Test
    void rejectsMissingIntentHandlerAtRuntime() {
        var baseDefinition = intentLookupDefinition();
        var entrance = baseDefinition.world().scenes().get(0);
        var hall = baseDefinition.world().scenes().get(1);

        var sceneWithoutHandler = lookupSceneWith(
                entrance,
                entrance.intents(),
                List.of());

        var definition = lookupDefinitionWithScenes(
                baseDefinition,
                List.of(sceneWithoutHandler, hall));

        var original = stateFactory.create(baseDefinition);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Missing handler for intent 'look' in scene 'entrance'");
    }

    @Test
    void rejectsDuplicateIntentHandlerAtRuntime() {
        var baseDefinition = intentLookupDefinition();
        var entrance = baseDefinition.world().scenes().get(0);
        var hall = baseDefinition.world().scenes().get(1);
        var handler = entrance.intentHandlers().get(0);

        var duplicateHandlerScene = lookupSceneWith(
                entrance,
                entrance.intents(),
                List.of(handler, handler));

        var definition = lookupDefinitionWithScenes(
                baseDefinition,
                List.of(duplicateHandlerScene, hall));

        var original = stateFactory.create(baseDefinition);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Ambiguous handler for intent 'look' in scene 'entrance'");
    }

    @Test
    void doesNotResolveHandlerFromAnotherScene() {
        var baseDefinition = intentLookupDefinition();
        var entrance = baseDefinition.world().scenes().get(0);
        var hall = baseDefinition.world().scenes().get(1);

        var entranceWithoutHandler = lookupSceneWith(
                entrance,
                entrance.intents(),
                List.of());

        var hallWithForeignHandler = lookupSceneWith(
                hall,
                hall.intents(),
                List.of(
                        hall.intentHandlers().get(0),
                        new IntentHandler(
                                "look",
                                100,
                                Optional.empty(),
                                List.of(),
                                List.of())));

        var definition = lookupDefinitionWithScenes(
                baseDefinition,
                List.of(
                        entranceWithoutHandler,
                        hallWithForeignHandler));

        var original = stateFactory.create(baseDefinition);

        assertIntentLookupFailure(
                IllegalStateException.class,
                definition,
                original,
                "look",
                "Missing handler for intent 'look' in scene 'entrance'");
    }

    private GameDefinition intentLookupDefinition() {
        return parser.parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    intents {
                        intent look {
                            description: "Look around."
                        }
                    }
                    on look chance 100 {
                        success {}
                        fail {}
                    }
                }
                scene hall {
                    description: "Hall"
                    intents {
                        intent travel {
                            description: "Travel."
                        }
                    }
                    on travel chance 100 {
                        success {}
                        fail {}
                    }
                }
            } }
            """);
    }

    private GameDefinition lookupDefinitionWithScenes(
            GameDefinition original,
            List<SceneDefinition> scenes) {

        return new GameDefinition(
                original.initPrompt(),
                original.items(),
                original.actors(),
                original.variables(),
                original.start(),
                original.rules(),
                new World(scenes));
    }

    private SceneDefinition lookupSceneWith(
            SceneDefinition original,
            List<IntentDefinition> intents,
            List<IntentHandler> handlers) {

        return new SceneDefinition(
                original.name(),
                original.description(),
                original.presentActors(),
                original.onEnterActions(),
                original.onExitActions(),
                intents,
                handlers,
                original.endScene());
    }

    private <T extends Throwable> void assertIntentLookupFailure(
            Class<T> exceptionType,
            GameDefinition definition,
            GameState original,
            String intentName,
            String expectedMessage) {

        var originalSnapshot = new GameState(
                original.currentSceneName(),
                original.variables(),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                original.finished());

        var exception = assertThrows(
                exceptionType,
                () -> engine.executeIntent(
                        definition,
                        original,
                        intentName));

        assertEquals(expectedMessage, exception.getMessage());
        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void falseRequiresSelectsFailWithoutRandomRoll() {
        String source = """
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    intents {
                        intent attempt {
                            description: "Attempt."
                        }
                    }
                    on attempt chance 50 {
                        requires {
                            hp is greater than 10
                        }
                        success {
                            add 100 to hp
                            narrate "Success."
                        }
                        fail {
                            add 1 to hp
                            narrate "Requirements not met."
                        }
                    }
                }
            } }
            """;

        var definition = parser.parse(source);
        var definitionSnapshot = parser.parse(source);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        var expectedState = new GameState(
                "entrance",
                Map.of("hp", 8),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                false);

        assertEquals(expectedState, result.state());

        assertEquals(
                List.of("Requirements not met."),
                result.outputs());

        assertEquals(
                definition.world().scenes().get(0).intents(),
                result.availableIntents());

        assertFalse(result.finished());
        assertEquals(originalSnapshot, original);
        assertEquals(definitionSnapshot, definition);
        assertEquals(0, random.calls());
    }

    @Test
    void trueRequiresThenPassingChanceSelectsSuccess() {
        assertIntentChanceBranch(
                50,
                "requires { hp is greater than 0 }",
                "Success.",
                49);
    }

    @Test
    void missingRequiresStillUsesChance() {
        assertIntentChanceBranch(
                50,
                "",
                "Fail.",
                50);
    }

    @Test
    void zeroChanceSelectsFailWithoutRandomRoll() {
        assertIntentChanceBranch(
                0,
                "",
                "Fail.");
    }

    @Test
    void hundredChanceSelectsSuccessWithoutRandomRoll() {
        assertIntentChanceBranch(
                100,
                "",
                "Success.");
    }

    @Test
    void rollBelowChanceSucceeds() {
        assertIntentChanceBranch(
                50,
                "",
                "Success.",
                49);
    }

    @Test
    void rollEqualToChanceFails() {
        assertIntentChanceBranch(
                50,
                "",
                "Fail.",
                50);
    }

    @Test
    void rollAboveChanceFails() {
        assertIntentChanceBranch(
                50,
                "",
                "Fail.",
                51);
    }

    @Test
    void rejectsOutOfRangeProgrammaticIntentChanceWithDocumentedPrecedence() {
        for (String requires : List.of(
                "requires { hp is less than 0 }",
                "requires { hp is less than \"7\" }")) {

            var baseDefinition = intentChanceDefinition(100, requires);
            var scene = baseDefinition.world().scenes().get(0);
            var handler = scene.intentHandlers().get(0);

            for (int chance : new int[] {-1, 101}) {
                var invalidHandler = new IntentHandler(
                        handler.intentName(),
                        chance,
                        handler.requires(),
                        handler.successActions(),
                        handler.failActions());

                var invalidScene = new SceneDefinition(
                        scene.name(),
                        scene.description(),
                        scene.presentActors(),
                        scene.onEnterActions(),
                        scene.onExitActions(),
                        scene.intents(),
                        List.of(invalidHandler),
                        scene.endScene());

                var definition = new GameDefinition(
                        baseDefinition.initPrompt(),
                        baseDefinition.items(),
                        baseDefinition.actors(),
                        baseDefinition.variables(),
                        baseDefinition.start(),
                        baseDefinition.rules(),
                        new World(List.of(invalidScene)));

                var generator = new IntentSequenceRandom();
                var engine = engineWithIntentRandom(generator);

                var original = stateFactory.create(definition);
                var originalSnapshot = stateFactory.create(definition);

                var exception = assertThrows(
                        IllegalArgumentException.class,
                        () -> engine.executeIntent(
                                definition,
                                original,
                                "attempt"));

                assertEquals(
                        "Intent 'attempt' chance must be between 0 and 100: "
                                + chance,
                        exception.getMessage());

                assertEquals(originalSnapshot, original);
                assertEquals(0, generator.calls());
            }
        }
    }

    @Test
    void conditionFailureDoesNotExecuteBranchOrConsumeRandomValue() {
        var definition = parser.parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    intents {
                        intent attempt {
                            description: "Attempt."
                        }
                    }
                    on attempt chance 50 {
                        requires {
                            hp is less than "7"
                        }
                        success {
                            divide hp by 0
                        }
                        fail {
                            divide hp by 0
                        }
                    }
                }
            } }
            """);

        var generator = new IntentSequenceRandom();
        var engine = engineWithIntentRandom(generator);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> engine.executeIntent(
                        definition,
                        original,
                        "attempt"));

        assertTrue(
                exception.getMessage().contains("LESS_THAN"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("Integer"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("String"),
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, generator.calls());
    }

    private GameDefinition intentChanceDefinition(
            int chance,
            String requires) {

        return parser.parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    intents {
                        intent attempt {
                            description: "Attempt."
                        }
                    }
                    on attempt chance %d {
                        %s
                        success {
                            add 3 to hp
                            narrate "Success."
                        }
                        fail {
                            subtract 2 from hp
                            narrate "Fail."
                        }
                    }
                }
            } }
            """.formatted(chance, requires));
    }

    private GameEngine engineWithIntentRandom(
            IntentSequenceRandom generator) {

        var executor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                generator);

        return new GameEngine(
                stateFactory,
                executor,
                conditionEvaluator,
                generator);
    }

    private void assertIntentChanceBranch(
            int chance,
            String requires,
            String expectedOutput,
            int... rolls) {

        var definition = intentChanceDefinition(chance, requires);
        var definitionSnapshot = intentChanceDefinition(chance, requires);

        var generator = new IntentSequenceRandom(rolls);
        var engine = engineWithIntentRandom(generator);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        int expectedHp = expectedOutput.equals("Success.") ? 10 : 5;

        var expectedState = new GameState(
                "entrance",
                Map.of("hp", expectedHp),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                false);

        assertEquals(expectedState, result.state());
        assertEquals(List.of(expectedOutput), result.outputs());

        assertEquals(
                definition.world().scenes().get(0).intents(),
                result.availableIntents());

        assertFalse(result.finished());
        assertEquals(originalSnapshot, original);
        assertEquals(definitionSnapshot, definition);
        assertEquals(rolls.length, generator.calls());
    }

    @Test
    void executesOnlySelectedIntentBranch() {
        for (boolean success : new boolean[] {true, false}) {
            String selectedActions = """
                add 3 to hp
                narrate "Selected."
                """;

            String unselectedActions = """
                divide hp by 0
                """;

            var definition = parser.parse("""
                vars {
                    hp: 7
                }
                world { scenes {
                    scene entrance {
                        description: "Entrance"
                        intents {
                            intent attempt {
                                description: "Attempt."
                            }
                        }
                        on attempt chance %d {
                            success {
                                %s
                            }
                            fail {
                                %s
                            }
                        }
                    }
                } }
                """.formatted(
                    success ? 100 : 0,
                    success ? selectedActions : unselectedActions,
                    success ? unselectedActions : selectedActions));

            var original = stateFactory.create(definition);
            var originalSnapshot = stateFactory.create(definition);

            var result = engine.executeIntent(
                    definition,
                    original,
                    "attempt");

            var expectedState = new GameState(
                    "entrance",
                    Map.of("hp", 10),
                    original.inventory(),
                    original.itemStates(),
                    original.actorStates(),
                    false);

            assertEquals(expectedState, result.state());
            assertEquals(List.of("Selected."), result.outputs());

            assertEquals(
                    definition.world().scenes().get(0).intents(),
                    result.availableIntents());

            assertFalse(result.finished());
            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void emptySelectedBranchReturnsEquivalentStateAndNoOutput() {
        for (boolean success : new boolean[] {true, false}) {
            var definition = intentBranchDefinition(
                    success ? 100 : 0,
                    success ? "" : "divide hp by 0",
                    success ? "divide hp by 0" : "");

            var original = stateFactory.create(definition);
            var originalSnapshot = stateFactory.create(definition);

            var result = engine.executeIntent(
                    definition,
                    original,
                    "attempt");

            assertSame(original, result.state());
            assertTrue(result.outputs().isEmpty());

            assertEquals(
                    definition.world().scenes().get(0).intents(),
                    result.availableIntents());

            assertFalse(result.finished());
            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void intentBranchThreadsStateAndOutputsInDeclarationOrder() {
        var definition = intentBranchDefinition(
                100,
                """
                narrate "Before."
                add 3 to hp
                multiply hp by 2
                captain says "Middle."
                use report
                narrate "After."
                """,
                "divide hp by 0");

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertEquals(
                expectedIntentState(original, "entrance", 20, false),
                result.state());

        assertEquals(
                List.of(
                        "Before.",
                        "captain: Middle.",
                        "Rule output.",
                        "After."),
                result.outputs());

        assertEquals(
                definition.world().scenes().get(0).intents(),
                result.availableIntents());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void intentBranchCanInvokeRuleAndRandomActions() {
        var definition = intentBranchDefinition(
                50,
                """
                narrate "Before."
                use increase(3)
                random 50 {
                    add hp to hp
                    narrate "Random output."
                }
                narrate "After."
                """,
                "divide hp by 0");

        var generator = new IntentSequenceRandom(49, 49);
        var engine = engineWithIntentRandom(generator);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertEquals(
                expectedIntentState(original, "entrance", 20, false),
                result.state());

        assertEquals(
                List.of(
                        "Before.",
                        "Increased.",
                        "Random output.",
                        "After."),
                result.outputs());

        assertEquals(originalSnapshot, original);
        assertEquals(2, generator.calls());
    }

    @Test
    void intentBranchCanTransitionAndReturnsTargetSceneIntents() {
        var definition = intentBranchDefinition(
                100,
                """
                narrate "Before transition."
                go to hall
                subtract 1 from hp
                narrate "After transition."
                """,
                "divide hp by 0");

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertEquals(
                expectedIntentState(original, "hall", 26, false),
                result.state());

        assertEquals(
                List.of(
                        "Before transition.",
                        "Exit.",
                        "Hall enter.",
                        "After transition."),
                result.outputs());

        assertEquals(
                definition.world().scenes().get(1).intents(),
                result.availableIntents());

        assertEquals(
                List.of("wait", "look"),
                result.availableIntents().stream()
                        .map(intent -> intent.name())
                        .toList());

        assertFalse(result.finished());
        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void intentBranchRejectsSecondSceneTransition() {
        var definition = intentBranchDefinition(
                100,
                """
                go to hall
                go to entrance
                """,
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> engine.executeIntent(
                        definition,
                        original,
                        "attempt"));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void terminalTargetReturnsFinishedResultWithoutAvailableIntents() {
        var definition = intentBranchDefinition(
                100,
                """
                narrate "Before ending."
                go to ending
                narrate "After ending."
                """,
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertEquals(
                expectedIntentState(original, "ending", 10, true),
                result.state());

        assertEquals(
                List.of(
                        "Before ending.",
                        "Exit.",
                        "Ending enter.",
                        "After ending."),
                result.outputs());

        assertTrue(result.finished());
        assertEquals(result.state().finished(), result.finished());
        assertTrue(result.availableIntents().isEmpty());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void failedIntentTurnDoesNotPublishPartialStateOrOutputs() {
        var definition = intentBranchDefinition(
                100,
                """
                add 3 to hp
                narrate "Partial branch output."
                go to hall
                narrate "Partial post-transition output."
                divide hp by 0
                """,
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> engine.executeIntent(
                        definition,
                        original,
                        "attempt"));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals("entrance", original.currentSceneName());
        assertEquals(7, original.variables().get("hp"));
        assertFalse(original.finished());
        assertEquals(0, random.calls());
    }

    @Test
    void failedIntentTurnDoesNotRollBackConsumedRandomValue() {
        var definition = intentBranchDefinition(
                50,
                """
                add 3 to hp
                narrate "Partial output."
                divide hp by 0
                """,
                "narrate \"Fail.\"");

        var generator = new IntentSequenceRandom(49, 50);
        var engine = engineWithIntentRandom(generator);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        assertThrows(
                ArithmeticException.class,
                () -> engine.executeIntent(
                        definition,
                        original,
                        "attempt"));

        assertEquals(1, generator.calls());
        assertEquals(originalSnapshot, original);

        var secondResult = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertSame(original, secondResult.state());
        assertEquals(List.of("Fail."), secondResult.outputs());
        assertEquals(2, generator.calls());
        assertEquals(originalSnapshot, original);
    }

    @Test
    void availableIntentsPreserveFinalSceneDeclarationOrder() {
        var definition = intentBranchDefinition(
                100,
                "go to hall",
                "");

        var original = stateFactory.create(definition);

        var result = engine.executeIntent(
                definition,
                original,
                "attempt");

        assertEquals("hall", result.state().currentSceneName());

        assertEquals(
                List.of("wait", "look"),
                result.availableIntents().stream()
                        .map(intent -> intent.name())
                        .toList());

        assertEquals(
                definition.world().scenes().get(1).intents(),
                result.availableIntents());

        assertFalse(result.finished());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.availableIntents().clear());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().add("Unexpected."));

        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    private static final class IntentSequenceRandom extends Random {

        private final int[] rolls;
        private int calls;

        private IntentSequenceRandom(int... rolls) {
            this.rolls = rolls.clone();

            for (int roll : this.rolls) {
                if (roll < 0 || roll >= 100) {
                    throw new IllegalArgumentException(
                            "Test roll must be between 0 and 99: " + roll);
                }
            }
        }

        @Override
        public int nextInt(int bound) {
            if (bound != 100) {
                throw new AssertionError(
                        "Expected nextInt(100), actual bound: " + bound);
            }

            calls++;

            if (calls > rolls.length) {
                throw new AssertionError(
                        "Unexpected random generator call: " + calls);
            }

            return rolls[calls - 1];
        }

        private int calls() {
            return calls;
        }
    }

    private GameDefinition intentBranchDefinition(
            int chance,
            String successActions,
            String failActions) {

        return parser.parse("""
            vars {
                hp: 7
                status: "ready"
            }
            items {
                stackable item GoldCoin {
                    description: "Coin"
                    value: 1
                }
            }
            actors {
                actor Guard {
                    description: "Guard"
                    suspicion: 2
                }
                captain as Guard
            }
            rules {
                rule report chance 100 {
                    success {
                        narrate "Rule output."
                    }
                    fail {}
                }
                rule increase(amount) chance 100 {
                    success {
                        add amount to hp
                        narrate "Increased."
                    }
                    fail {}
                }
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    present {
                        captain
                    }
                    on exit {
                        add 2 to hp
                        narrate "Exit."
                    }
                    intents {
                        intent attempt {
                            description: "Attempt."
                        }
                    }
                    on attempt chance %d {
                        success {
                            %s
                        }
                        fail {
                            %s
                        }
                    }
                }
                scene hall {
                    description: "Hall"
                    on enter {
                        multiply hp by 3
                        narrate "Hall enter."
                    }
                    intents {
                        intent wait {
                            description: "Wait."
                        }
                        intent look {
                            description: "Look around."
                        }
                    }
                    on wait chance 100 {
                        success {}
                        fail {}
                    }
                    on look chance 100 {
                        success {}
                        fail {}
                    }
                }
                scene ending {
                    description: "Ending"
                    end scene
                    on enter {
                        add 1 to hp
                        narrate "Ending enter."
                    }
                }
            } }
            """.formatted(chance, successActions, failActions));
    }

    private GameState expectedIntentState(
            GameState original,
            String sceneName,
            int hp,
            boolean finished) {

        var variables = new LinkedHashMap<>(original.variables());
        variables.put("hp", hp);

        return new GameState(
                sceneName,
                variables,
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                finished);
    }

}