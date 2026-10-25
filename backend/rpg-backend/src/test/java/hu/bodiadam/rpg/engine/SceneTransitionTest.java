package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.action.*;
import hu.bodiadam.rpg.dsl.model.condition.Condition;
import hu.bodiadam.rpg.dsl.model.expression.LiteralExpression;
import hu.bodiadam.rpg.dsl.model.expression.ReferenceExpression;
import hu.bodiadam.rpg.dsl.model.scene.SceneDefinition;
import hu.bodiadam.rpg.dsl.model.scene.World;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.runtime.ActorRuntimeState;
import hu.bodiadam.rpg.runtime.GameState;
import hu.bodiadam.rpg.runtime.GameStateFactory;

import java.util.*;

import hu.bodiadam.rpg.runtime.ItemRuntimeState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SceneTransitionTest {

    private final ExpressionEvaluator expressionEvaluator =
            new ExpressionEvaluator();

    private final ConditionEvaluator conditionEvaluator =
            new ConditionEvaluator(expressionEvaluator);

    private final NoRollRandom random = new NoRollRandom();

    private final ActionExecutor executor = new ActionExecutor(
            expressionEvaluator,
            conditionEvaluator,
            random);

    private final GameStateFactory stateFactory =
            new GameStateFactory();

    private final GameDefinition definition =
            new DslParserFacade().parse("""
                    vars {
                        hp: 7
                        doorOpen: false
                        status: "ready"
                    }
                    items {
                        item Knife {
                            description: "Knife"
                            damage: 3
                        }
                    }
                    actors {
                        actor Guard {
                            description: "Guard"
                            suspicion: 2
                        }
                    }
                    world { scenes {
                        scene entrance {
                            description: "Entrance"
                        }
                        scene hall {
                            description: "Hall"
                        }
                    } }
                    """);

    @Test
    void movesToResolvedSceneWithoutLifecycleActions() {
        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        assertEquals("entrance", original.currentSceneName());
        assertFalse(original.finished());

        var result = executor.execute(
                new GoToAction("hall"),
                definition,
                original,
                Map.of());

        assertNotSame(original, result.state());

        assertEquals("hall", result.state().currentSceneName());
        assertFalse(result.state().finished());

        assertEquals(
                original.variables(),
                result.state().variables());

        assertEquals(
                original.inventory(),
                result.state().inventory());

        assertEquals(
                original.itemStates(),
                result.state().itemStates());

        assertEquals(
                original.actorStates(),
                result.state().actorStates());

        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void executeDelegatesToSingleActionBlock() {
        var original = stateFactory.create(definition);
        var action = new AddAction(
                new LiteralExpression(3),
                new ReferenceExpression("hp", Optional.empty()));

        var singleResult = executor.execute(
                action, definition, original, Map.of());

        var blockResult = executor.executeAll(
                List.of(action), definition, original, Map.of());

        assertEquals(singleResult, blockResult);
        assertEquals(10, blockResult.state().variables().get("hp"));
        assertTrue(blockResult.outputs().isEmpty());
        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    @Test
    void executesActionBlockInDeclarationOrder() {
        var original = stateFactory.create(definition);

        var result = executor.executeAll(
                List.of(
                        new NarrateAction("Before."),
                        new AddAction(
                                new LiteralExpression(3),
                                new ReferenceExpression(
                                        "hp", Optional.empty())),
                        new MultiplyAction(
                                new ReferenceExpression(
                                        "hp", Optional.empty()),
                                new LiteralExpression(2)),
                        new NarrateAction("After.")),
                definition,
                original,
                Map.of());

        var expectedVariables =
                new java.util.LinkedHashMap<>(original.variables());
        expectedVariables.put("hp", 20);

        var expectedState = new hu.bodiadam.rpg.runtime.GameState(
                original.currentSceneName(),
                expectedVariables,
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                original.finished());

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Before.", "After."), result.outputs());
        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsNullActionBlock() {
        var original = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.executeAll(
                        null,
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "actions must not be null",
                exception.getMessage());

        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsNullActionInsideBlock() {
        var original = stateFactory.create(definition);

        var actions = new ArrayList<GameAction>();

        actions.add(new DivideAction(
                new ReferenceExpression("hp", Optional.empty()),
                new LiteralExpression(0)));

        actions.add(null);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.executeAll(
                        actions,
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "actions must not contain null",
                exception.getMessage());

        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsNullOrBlankTargetSceneName() {
        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        for (String targetName : new String[] {
                null, "", " ", "\t\n"
        }) {
            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new GoToAction(targetName),
                            definition,
                            original,
                            Map.of()));

            assertEquals(
                    "Target scene name must not be null or blank",
                    exception.getMessage());

            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void rejectsUnknownTargetBeforeRunningExitActions() {
        var definition = new DslParserFacade().parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        narrate "Exit started."
                        divide hp by 0
                    }
                }
                scene hall {
                    description: "Hall"
                }
            } }
            """);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new GoToAction("missing"),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Unknown target scene: missing",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsAmbiguousTargetSceneAtRuntime() {
        var entrance = definition.world().scenes().get(0);
        var hall = definition.world().scenes().get(1);

        var ambiguousDefinition = definitionWithScenes(
                List.of(entrance, hall, hall));

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        ambiguousDefinition,
                        original,
                        Map.of()));

        assertEquals(
                "Ambiguous target scene: hall",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsMissingCurrentSceneAsStateInconsistency() {
        var initial = stateFactory.create(definition);

        var original = new GameState(
                "missingSource",
                initial.variables(),
                initial.inventory(),
                initial.itemStates(),
                initial.actorStates(),
                false);

        var originalSnapshot = new GameState(
                original.currentSceneName(),
                original.variables(),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                original.finished());

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Unknown current scene: missingSource",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsAmbiguousCurrentSceneAsStateInconsistency() {
        var entrance = definition.world().scenes().get(0);
        var hall = definition.world().scenes().get(1);

        var ambiguousDefinition = definitionWithScenes(
                List.of(entrance, entrance, hall));

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        ambiguousDefinition,
                        original,
                        Map.of()));

        assertEquals(
                "Ambiguous current scene: entrance",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void runsExitThenSwitchThenEnter() {
        var definition = lifecycleDefinition(
                """
                add 2 to hp
                narrate "Exit."
                """,
                """
                multiply hp by 3
                narrate "Enter."
                """,
                "");

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                27,
                List.of("Exit.", "Enter."));
    }

    @Test
    void collectsBeforeExitEnterAndAfterOutputsInOrder() {
        var definition = lifecycleDefinition(
                "narrate \"Exit.\"",
                "narrate \"Enter.\"",
                "");

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(
                        new NarrateAction("Before."),
                        new GoToAction("hall"),
                        new NarrateAction("After.")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                7,
                List.of("Before.", "Exit.", "Enter.", "After."));
    }

    @Test
    void passesExitStateIntoTargetEnterActions() {
        var definition = lifecycleDefinition(
                "add 2 to hp",
                "use increase(hp)",
                """
                rule increase(amount) chance 100 {
                    success {
                        add amount to hp
                    }
                    fail {}
                }
                """);

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                18,
                List.of());
    }

    @Test
    void passesEnterStateBackToRemainingCallerActions() {
        var definition = lifecycleDefinition(
                "add 2 to hp",
                "multiply hp by 3",
                "");

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(
                        new GoToAction("hall"),
                        new SubtractAction(
                                new LiteralExpression(1),
                                new ReferenceExpression(
                                        "hp", Optional.empty()))),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                26,
                List.of());
    }

    @Test
    void allowsEmptyExitAndEnterBlocks() {
        var definition = lifecycleDefinition("", "", "");
        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                7,
                List.of());
    }

    @Test
    void preservesRuntimeStateAcrossSceneSwitch() {
        var definition = lifecycleDefinition("", "", "");
        var initial = stateFactory.create(definition);

        var itemStates = new LinkedHashMap<>(initial.itemStates());
        itemStates.put(
                "GoldCoin",
                new ItemRuntimeState(
                        "GoldCoin",
                        Map.of("value", 99)));

        var actorStates = new LinkedHashMap<>(initial.actorStates());
        actorStates.put(
                "Guard",
                new ActorRuntimeState(
                        "Guard",
                        Map.of("suspicion", 42)));

        var original = new GameState(
                initial.currentSceneName(),
                initial.variables(),
                Map.of("GoldCoin", 6),
                itemStates,
                actorStates,
                initial.finished());

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                7,
                List.of());

        assertEquals(
                99,
                result.state().itemStates().get("GoldCoin")
                        .properties().get("value"));

        assertEquals(
                42,
                result.state().actorStates().get("Guard")
                        .properties().get("suspicion"));
    }

    @Test
    void lifecycleBlocksDoNotInheritCallerRuleParameters() {
        for (boolean inExit : new boolean[] {true, false}) {
            var definition = lifecycleDefinition(
                    inExit ? "add amount to hp" : "",
                    inExit ? "" : "add amount to hp",
                    """
                    rule travel(amount) chance 100 {
                        success {
                            go to hall
                        }
                        fail {}
                    }
                    """);

            var original = stateFactory.create(definition);
            var originalSnapshot = copyTransitionState(original);

            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction(
                                    "travel",
                                    List.of(new LiteralExpression(99))),
                            definition,
                            original,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains("amount"),
                    exception.getMessage());

            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }

        var definition = lifecycleDefinition(
                "add hp to hp",
                "add hp to hp",
                """
                rule travel(hp) chance 100 {
                    success {
                        go to hall
                    }
                    fail {}
                }
                """);

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(
                        new UseAction(
                                "travel",
                                List.of(new LiteralExpression(99)))),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                28,
                List.of());
    }

    @Test
    void lifecycleBlocksCanCallRuleWithExplicitGlobalArgument() {
        var definition = lifecycleDefinition(
                "use increase(hp)",
                "use increase(hp)",
                """
                rule increase(amount) chance 100 {
                    success {
                        add amount to hp
                        narrate "Increased."
                    }
                    fail {}
                }
                """);

        var original = stateFactory.create(definition);

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                28,
                List.of("Increased.", "Increased."));
    }

    @Test
    void preservesActiveRulePathAcrossSceneLifecycle() {
        var definition = lifecycleDefinition(
                "",
                "use travel",
                """
                rule travel chance 100 {
                    success {
                        go to hall
                    }
                    fail {}
                }
                """);

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("travel", List.of()),
                        definition,
                        original,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("Cyclic rule execution"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("travel -> travel"),
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsSecondDirectTransitionInSameActionBlock() {
        var definition = lifecycleDefinition("", "", "");
        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.executeAll(
                        List.of(
                                new GoToAction("hall"),
                                new GoToAction("entrance")),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsTransitionFromSourceExitBlock() {
        var definition = lifecycleDefinition(
                "go to hall",
                "",
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsTransitionFromTargetEnterBlock() {
        var definition = lifecycleDefinition(
                "",
                "go to entrance",
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsSecondTransitionThroughNestedRuleOrRandom() {
        var definition = lifecycleDefinition(
                "",
                "",
                """
                rule returnToEntrance chance 100 {
                    success {
                        go to entrance
                    }
                    fail {}
                }
                """);

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var secondTransitions = List.<GameAction>of(
                new UseAction("returnToEntrance", List.of()),
                new RandomAction(
                        100,
                        List.of(new GoToAction("entrance"))),
                new RandomAction(
                        100,
                        List.of(
                                new UseAction(
                                        "returnToEntrance",
                                        List.of()))));

        for (GameAction secondTransition : secondTransitions) {
            var exception = assertThrows(
                    IllegalStateException.class,
                    () -> executor.executeAll(
                            List.of(
                                    new GoToAction("hall"),
                                    secondTransition),
                            definition,
                            original,
                            Map.of()));

            assertEquals(
                    "Only one scene transition is allowed per execution block",
                    exception.getMessage());

            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void allowsTransitionInSeparatePublicExecutionBlocks() {
        var definition = lifecycleDefinition("", "", "");
        var original = stateFactory.create(definition);

        var first = executor.execute(
                new GoToAction("hall"),
                definition,
                original,
                Map.of());

        var firstSnapshot = copyTransitionState(first.state());

        var second = executor.executeAll(
                List.of(new GoToAction("entrance")),
                definition,
                first.state(),
                Map.of());

        assertTransitionResult(
                original,
                first,
                "hall",
                7,
                List.of());

        assertEquals(original, second.state());
        assertTrue(second.outputs().isEmpty());

        assertEquals(firstSnapshot, first.state());
        assertEquals(stateFactory.create(definition), original);
        assertEquals(0, random.calls());
    }

    @Test
    void sameSceneTransitionRunsExitAndEnterAsReentry() {
        var definition = new DslParserFacade().parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        add 2 to hp
                        narrate "Exit."
                    }
                    on enter {
                        multiply hp by 3
                        narrate "Enter."
                    }
                }
                scene hall {
                    description: "Hall"
                }
            } }
            """);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = executor.execute(
                new GoToAction("entrance"),
                definition,
                original,
                Map.of());

        var expectedState = new GameState(
                "entrance",
                Map.of("hp", 27),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                false);

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Exit.", "Enter."), result.outputs());
        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void sameSceneReentryConsumesTransitionAllowance() {
        var definition = lifecycleDefinition(
                "narrate \"Exit.\"",
                "narrate \"Enter.\"",
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.executeAll(
                        List.of(
                                new GoToAction("entrance"),
                                new GoToAction("hall")),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Only one scene transition is allowed per execution block",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void keepsFinishedFalseWhenEnteringNonTerminalScene() {
        var definition = lifecycleDefinition(
                "add 2 to hp",
                "multiply hp by 3",
                "");

        var original = stateFactory.create(definition);

        assertFalse(original.finished());

        var result = executeCheckedBlock(
                List.of(new GoToAction("hall")),
                definition,
                original,
                Map.of());

        assertTransitionResult(
                original,
                result,
                "hall",
                27,
                List.of());

        assertFalse(result.state().finished());
    }

    @Test
    void rejectsTransitionFromTerminalCurrentScene() {
        var definition = new DslParserFacade().parse("""
            vars {
                hp: 7
            }
            world { scenes {
                scene ending {
                    description: "Ending"
                    end scene
                    on exit {
                        divide hp by 0
                    }
                }
                scene hall {
                    description: "Hall"
                }
            } }
            """);

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        assertTrue(original.finished());

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new GoToAction("hall"),
                        definition,
                        original,
                        Map.of()));

        assertEquals(
                "Cannot transition from terminal scene: ending",
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsFinishedFlagThatDisagreesWithCurrentScene() {
        for (boolean terminalSource : new boolean[] {false, true}) {
            var definition = new DslParserFacade().parse("""
                vars {
                    hp: 7
                }
                world { scenes {
                    scene entrance {
                        description: "Entrance"
                        %s
                        on exit {
                            divide hp by 0
                        }
                    }
                    scene hall {
                        description: "Hall"
                    }
                } }
                """.formatted(
                    terminalSource ? "end scene" : ""));

            var initial = stateFactory.create(definition);

            var original = new GameState(
                    initial.currentSceneName(),
                    initial.variables(),
                    initial.inventory(),
                    initial.itemStates(),
                    initial.actorStates(),
                    !terminalSource);

            var originalSnapshot = copyTransitionState(original);

            var exception = assertThrows(
                    IllegalStateException.class,
                    () -> executor.execute(
                            new GoToAction("hall"),
                            definition,
                            original,
                            Map.of()));

            assertEquals(
                    "Finished flag disagrees with current scene: entrance",
                    exception.getMessage());

            assertEquals(originalSnapshot, original);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void failedExitDoesNotPublishPartialStateOrOutput() {
        var definition = lifecycleDefinition(
                """
                add 2 to hp
                narrate "Partial exit output."
                divide hp by 0
                """,
                "narrate \"Enter must not run.\"",
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("amount", 99);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> executor.executeAll(
                        List.of(
                                new NarrateAction("Before."),
                                new GoToAction("hall"),
                                new NarrateAction("After.")),
                        definition,
                        original,
                        parameters));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(parametersBefore, parameters);
        assertEquals("entrance", original.currentSceneName());
        assertEquals(7, original.variables().get("hp"));
        assertEquals(0, random.calls());
    }

    @Test
    void failedEnterDoesNotPublishExitStateTransitionOrOutput() {
        var definition = lifecycleDefinition(
                """
                add 2 to hp
                narrate "Exit output."
                """,
                """
                multiply hp by 3
                narrate "Partial enter output."
                divide hp by 0
                """,
                "");

        var original = stateFactory.create(definition);
        var originalSnapshot = copyTransitionState(original);

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("amount", 99);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> executor.executeAll(
                        List.of(
                                new NarrateAction("Before."),
                                new GoToAction("hall"),
                                new NarrateAction("After.")),
                        definition,
                        original,
                        parameters));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(originalSnapshot, original);
        assertEquals(parametersBefore, parameters);
        assertEquals("entrance", original.currentSceneName());
        assertEquals(7, original.variables().get("hp"));
        assertFalse(original.finished());
        assertEquals(0, random.calls());
    }

    @Test
    void marksTerminalTargetFinishedBeforeRunningEnterActions() {
        var definition = new DslParserFacade().parse("""
            vars {
                hp: 7
            }
            rules {
                rule finish chance 100 {
                    requires {
                        hp is greater than 0
                    }
                    success {
                        add 3 to hp
                        narrate "Finished."
                    }
                    fail {}
                }
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
                scene ending {
                    description: "Ending"
                    end scene
                    on enter {
                        use finish
                    }
                }
            } }
            """);

        var observingConditionEvaluator =
                new ConditionEvaluator(expressionEvaluator) {
                    @Override
                    public boolean evaluate(
                            Condition condition,
                            GameDefinition definition,
                            GameState state,
                            Map<String, Object> ruleParameters) {

                        assertEquals("ending", state.currentSceneName());
                        assertTrue(state.finished());

                        return super.evaluate(
                                condition,
                                definition,
                                state,
                                ruleParameters);
                    }
                };

        var executor = new ActionExecutor(
                expressionEvaluator,
                observingConditionEvaluator,
                random);

        var original = stateFactory.create(definition);
        var originalSnapshot = stateFactory.create(definition);

        var result = executor.execute(
                new GoToAction("ending"),
                definition,
                original,
                Map.of());

        var expectedState = new GameState(
                "ending",
                Map.of("hp", 10),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                true);

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Finished."), result.outputs());
        assertEquals(originalSnapshot, original);
        assertEquals(0, random.calls());
    }

    private static final class NoRollRandom extends Random {

        private int calls;

        @Override
        public int nextInt(int bound) {
            calls++;

            throw new AssertionError(
                    "Scene transition must not request a random roll");
        }

        private int calls() {
            return calls;
        }
    }

    private GameDefinition definitionWithScenes(
            List<SceneDefinition> scenes) {

        return new GameDefinition(
                definition.initPrompt(),
                definition.items(),
                definition.actors(),
                definition.variables(),
                definition.start(),
                definition.rules(),
                new World(scenes));
    }

    private GameDefinition lifecycleDefinition(
            String exitActions,
            String enterActions,
            String rules) {

        return new DslParserFacade().parse("""
            vars {
                hp: 7
                doorOpen: false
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
            }
            rules {
                %s
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                    on exit {
                        %s
                    }
                }
                scene hall {
                    description: "Hall"
                    on enter {
                        %s
                    }
                }
            } }
            """.formatted(rules, exitActions, enterActions));
    }

    private GameState copyTransitionState(GameState original) {
        return new GameState(
                original.currentSceneName(),
                original.variables(),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                original.finished());
    }

    private ActionExecutionResult executeCheckedBlock(
            List<GameAction> actions,
            GameDefinition definition,
            GameState original,
            Map<String, Object> parameters) {

        var originalSnapshot = copyTransitionState(original);
        var parametersBefore = new LinkedHashMap<>(parameters);

        var result = executor.executeAll(
                actions,
                definition,
                original,
                parameters);

        assertEquals(originalSnapshot, original);
        assertEquals(parametersBefore, parameters);
        assertEquals(0, random.calls());

        return result;
    }

    private void assertTransitionResult(
            GameState original,
            ActionExecutionResult result,
            String expectedScene,
            int expectedHp,
            List<String> expectedOutputs) {

        var variables = new LinkedHashMap<>(original.variables());
        variables.put("hp", expectedHp);

        var expectedState = new GameState(
                expectedScene,
                variables,
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                false);

        assertEquals(expectedState, result.state());
        assertEquals(expectedOutputs, result.outputs());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().add("Unexpected output"));
    }
}