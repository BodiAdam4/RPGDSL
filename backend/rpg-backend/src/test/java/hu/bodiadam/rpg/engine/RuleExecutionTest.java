package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.action.*;
import hu.bodiadam.rpg.dsl.model.expression.Expression;
import hu.bodiadam.rpg.dsl.model.expression.LiteralExpression;
import hu.bodiadam.rpg.dsl.model.expression.ReferenceExpression;
import hu.bodiadam.rpg.dsl.model.intent.RuleDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.runtime.GameState;

import java.util.*;

import hu.bodiadam.rpg.runtime.ItemRuntimeState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RuleExecutionTest {

    private final ExpressionEvaluator expressionEvaluator = new ExpressionEvaluator();

    private final ConditionEvaluator conditionEvaluator = new ConditionEvaluator(expressionEvaluator);

    private final NoRollRandom random = new NoRollRandom();

    private final ActionExecutor executor =
            new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

    private final GameDefinition definition =
            new DslParserFacade().parse("""
                    vars {
                        hp: 7
                        doorOpen: false
                        status: "ready"
                    }
                    rules {
                        rule recover chance 100 {
                            success {
                                add 3 to hp
                                narrate "Recovered."
                            }
                            fail {
                                narrate "Recovery failed."
                            }
                        }
                        rule increase(amount) chance 100 {
                            success {
                                add amount to hp
                            }
                            fail {}
                        }
                    }
                    world { scenes {
                        scene entrance {
                            description: "Entrance"
                        }
                    } }
                    """);

    private final GameState state = new GameState(
            "entrance",
            Map.of(
                    "hp", 7,
                    "doorOpen", false,
                    "status", "ready"),
            Map.of(),
            Map.of(),
            Map.of(),
            false);

    @Test
    void executesParameterlessRuleAndReturnsStateAndOutput() {
        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("recover", List.of()),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                "entrance",
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                Map.of(),
                Map.of(),
                Map.of(),
                false);

        assertNotSame(state, result.state());
        assertEquals(expectedState, result.state());
        assertEquals(List.of("Recovered."), result.outputs());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsUnknownRuleAtRuntime() {
        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new UseAction("missingRule", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("Unknown rule"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("missingRule"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsTooFewOrTooManyArgumentsAtRuntime() {
        var argumentLists = List.<List<Expression>>of(
                List.of(),
                List.of(
                        new LiteralExpression(2),
                        new LiteralExpression(3)));

        var originalSnapshot = snapshot(state);

        for (var arguments : argumentLists) {
            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction("increase", arguments),
                            definition,
                            state,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains("increase"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains("expected 1"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains(
                            "actual " + arguments.size()),
                    exception.getMessage());

            assertEquals(originalSnapshot, state);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void bindsArgumentsToParametersInDeclarationOrder() {
        var definition = new DslParserFacade().parse("""
            vars {
                hp: 7
                doorOpen: false
                status: "ready"
            }
            rules {
                rule change(zeta, alpha) chance 100 {
                    success {
                        add zeta to hp
                        subtract alpha from hp
                    }
                    fail {}
                }
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "change",
                        List.of(
                                new LiteralExpression(2),
                                new LiteralExpression(5))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                "entrance",
                Map.of(
                        "hp", 4,
                        "doorOpen", false,
                        "status", "ready"),
                Map.of(),
                Map.of(),
                Map.of(),
                false);

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void evaluatesArgumentsInCallerParameterScope() {
        var definition = bindingDefinition("""
            rule change(amount, bonus) chance 100 {
                success {
                    add amount to hp
                    subtract bonus from hp
                }
                fail {}
            }
            """);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("amount", 5);
        callerParameters.put("bonus", 2);

        var parametersBefore = new LinkedHashMap<>(callerParameters);
        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "change",
                        List.of(
                                new ReferenceExpression(
                                        "bonus", Optional.empty()),
                                new ReferenceExpression(
                                        "amount", Optional.empty()))),
                definition,
                state,
                callerParameters);

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 4,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(parametersBefore, callerParameters);
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void evaluatesArgumentsAgainstCurrentCallerState() {
        var definition = bindingDefinition("""
            rule increase(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var changedVariables = new LinkedHashMap<>(state.variables());
        changedVariables.put("hp", 20);

        var callerState = new GameState(
                state.currentSceneName(),
                changedVariables,
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        var originalSnapshot = snapshot(callerState);

        var result = executor.execute(
                new UseAction(
                        "increase",
                        List.of(
                                new ReferenceExpression(
                                        "hp", Optional.empty()))),
                definition,
                callerState,
                Map.of());

        var expectedVariables = new LinkedHashMap<>(
                callerState.variables());
        expectedVariables.put("hp", 40);

        var expectedState = new GameState(
                callerState.currentSceneName(),
                expectedVariables,
                callerState.inventory(),
                callerState.itemStates(),
                callerState.actorStates(),
                callerState.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, callerState);
        assertEquals(0, random.calls());
    }

    @Test
    void supportsIntegerBooleanAndStringParameters() {
        var definition = bindingDefinition("""
            rule check(amount, enabled, label) chance 100 {
                requires {
                    amount is equal to 3
                    and enabled is equal to true
                    and label is equal to "ready"
                }
                success {
                    add amount to hp
                    narrate "Matched."
                }
                fail {
                    narrate "Wrong value or type."
                }
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "check",
                        List.of(
                                new LiteralExpression(3),
                                new LiteralExpression(true),
                                new LiteralExpression("ready"))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Matched."), result.outputs());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void calleeParametersShadowGlobalVariables() {
        var definition = bindingDefinition("""
            rule check(status) chance 100 {
                requires {
                    status is equal to "local"
                }
                success {
                    add 1 to hp
                    narrate "Local parameter."
                }
                fail {
                    narrate "Global variable."
                }
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "check",
                        List.of(new LiteralExpression("local"))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 8,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Local parameter."), result.outputs());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void doesNotModifyCallerParameterMap() {
        var definition = bindingDefinition("""
            rule increase(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("amount", 99);
        callerParameters.put("source", 3);
        callerParameters.put("label", "caller");

        var parametersBefore = new LinkedHashMap<>(callerParameters);
        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "increase",
                        List.of(
                                new ReferenceExpression(
                                        "source", Optional.empty()))),
                definition,
                state,
                callerParameters);

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(parametersBefore, callerParameters);

        assertEquals(
                List.copyOf(parametersBefore.keySet()),
                List.copyOf(callerParameters.keySet()));

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsAmbiguousRuleDefinitionAtRuntime() {
        var baseDefinition = bindingDefinition("""
            rule increase(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var rule = baseDefinition.rules().get(0);

        var ambiguousDefinition = new GameDefinition(
                baseDefinition.initPrompt(),
                baseDefinition.items(),
                baseDefinition.actors(),
                baseDefinition.variables(),
                baseDefinition.start(),
                List.of(rule, rule),
                baseDefinition.world());

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("source", 3);

        var parametersBefore = new LinkedHashMap<>(callerParameters);
        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new UseAction(
                                "increase",
                                List.of(new LiteralExpression(3))),
                        ambiguousDefinition,
                        state,
                        callerParameters));

        assertTrue(
                exception.getMessage().contains("Ambiguous rule"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("increase"),
                exception.getMessage());

        assertEquals(parametersBefore, callerParameters);
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void falseRequiresRunsFailActionsWithoutRandomRoll() {
        var definition = bindingDefinition("""
            rule attempt(amount) chance 50 {
                requires {
                    amount is greater than 10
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
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "attempt",
                        List.of(new LiteralExpression(3))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 8,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());

        assertEquals(
                List.of("Requirements not met."),
                result.outputs());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void trueRequiresContinuesToChance() {
        assertRuleChanceBranch(
                50,
                "requires { hp is greater than 0 }",
                "Fail.",
                50);
    }

    @Test
    void missingRequiresContinuesToChance() {
        assertRuleChanceBranch(
                50,
                "",
                "Success.",
                49);
    }

    @Test
    void zeroRuleChanceRunsFailWithoutRandomRoll() {
        assertRuleChanceBranch(
                0,
                "",
                "Fail.");
    }

    @Test
    void hundredRuleChanceRunsSuccessWithoutRandomRoll() {
        assertRuleChanceBranch(
                100,
                "",
                "Success.");
    }

    @Test
    void rollBelowRuleChanceRunsSuccess() {
        assertRuleChanceBranch(
                50,
                "",
                "Success.",
                49);
    }

    @Test
    void rollEqualToRuleChanceRunsFail() {
        assertRuleChanceBranch(
                50,
                "",
                "Fail.",
                50);
    }

    @Test
    void rejectsRuleChanceOutsideZeroToHundred() {
        var baseDefinition = bindingDefinition("""
            rule attempt chance 100 {
                success {
                    narrate "Success."
                }
                fail {
                    narrate "Fail."
                }
            }
            """);

        var originalRule = baseDefinition.rules().get(0);
        var originalSnapshot = snapshot(state);

        for (int chance : new int[] {-1, 101}) {
            var invalidRule = new RuleDefinition(
                    originalRule.name(),
                    originalRule.parameters(),
                    chance,
                    originalRule.requires(),
                    originalRule.successActions(),
                    originalRule.failActions());

            var invalidDefinition = withRules(
                    baseDefinition,
                    List.of(invalidRule));

            var generator = new RuleSequenceRandom();

            var executor = new ActionExecutor(
                    expressionEvaluator,
                    conditionEvaluator,
                    generator);

            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction("attempt", List.of()),
                            invalidDefinition,
                            state,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains("attempt"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains(
                            Integer.toString(chance)),
                    exception.getMessage());

            assertEquals(originalSnapshot, state);
            assertEquals(0, generator.calls());
        }
    }

    @Test
    void allowsEmptySelectedRuleBranch() {
        for (int chance : new int[] {0, 100, 50}) {
            int[] rolls = chance == 50
                    ? new int[] {49, 50}
                    : new int[] {0};

            for (int roll : rolls) {
                boolean succeeds = chance == 100
                        || (chance == 50 && roll < chance);

                String successActions = succeeds
                        ? ""
                        : "narrate \"Unselected success.\"";

                String failActions = succeeds
                        ? "narrate \"Unselected fail.\""
                        : "";

                var definition = bindingDefinition("""
                    rule attempt chance %d {
                        success {
                            %s
                        }
                        fail {
                            %s
                        }
                    }
                    """.formatted(
                        chance,
                        successActions,
                        failActions));

                var generator = chance == 50
                        ? new RuleSequenceRandom(roll)
                        : new RuleSequenceRandom();

                var executor = new ActionExecutor(
                        expressionEvaluator,
                        conditionEvaluator,
                        generator);

                var originalSnapshot = snapshot(state);

                var result = executor.execute(
                        new UseAction("attempt", List.of()),
                        definition,
                        state,
                        Map.of());

                assertSame(state, result.state());
                assertTrue(result.outputs().isEmpty());
                assertEquals(originalSnapshot, state);
                assertEquals(
                        chance == 50 ? 1 : 0,
                        generator.calls());
            }
        }
    }

    @Test
    void executesSelectedRuleActionsInDeclarationOrder() {
        var definition = bindingDefinition("""
            rule change chance 100 {
                success {
                    add 3 to hp
                    multiply hp by 2
                    subtract 4 from hp
                }
                fail {
                    add 100 to hp
                }
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("change", List.of()),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 16,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void passesUpdatedStateToNextRuleAction() {
        var definition = bindingDefinition("""
            rule change chance 100 {
                success {
                    add 3 to hp
                    add hp to hp
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("change", List.of()),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 20,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void collectsRuleOutputsInDeclarationOrder() {
        var definition = bindingDefinition("""
            rule speak chance 100 {
                success {
                    narrate "Rule before."
                    random 100 {
                        narrate "Nested first."
                        captain says "Nested second."
                    }
                    narrate "Rule after."
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new NarrateAction("Before use."),
                                new UseAction("speak", List.of()),
                                new NarrateAction("After use."))),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());

        assertEquals(
                List.of(
                        "Before use.",
                        "Rule before.",
                        "Nested first.",
                        "captain: Nested second.",
                        "Rule after.",
                        "After use."),
                result.outputs());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void combinesStateOutputAndRandomActionsInsideRule() {
        var definition = sequenceRuleDefinition();
        var original = sequenceRuleState();
        var originalSnapshot = snapshot(original);

        var generator = new RuleSequenceRandom(49);

        var executor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                generator);

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("requested", 3);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var result = executor.execute(
                new UseAction(
                        "reward",
                        List.of(
                                new ReferenceExpression(
                                        "requested",
                                        Optional.empty()))),
                definition,
                original,
                parameters);

        var expectedState = new GameState(
                "entrance",
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                Map.of("GoldCoin", 2),
                original.itemStates(),
                original.actorStates(),
                false);

        assertEquals(expectedState, result.state());

        assertEquals(
                List.of(
                        "Reward begins.",
                        "Random success.",
                        "Reward ends."),
                result.outputs());

        assertEquals(originalSnapshot, original);
        assertEquals(parametersBefore, parameters);
        assertEquals(1, generator.calls());
    }

    @Test
    void keepsRandomActionBehaviorUnchangedAfterSequenceRefactor() {
        for (int roll : new int[] {49, 50}) {
            var definition = sequenceRuleDefinition();
            var original = sequenceRuleState();
            var originalSnapshot = snapshot(original);

            var generator = new RuleSequenceRandom(roll);

            var executor = new ActionExecutor(
                    expressionEvaluator,
                    conditionEvaluator,
                    generator);

            var result = executor.execute(
                    new RandomAction(
                            100,
                            List.of(
                                    new NarrateAction("Outer before."),
                                    new RandomAction(
                                            50,
                                            List.of(
                                                    new GiveAction(
                                                            Optional.of(
                                                                    new LiteralExpression(2)),
                                                            "GoldCoin"),
                                                    new AddAction(
                                                            new ReferenceExpression(
                                                                    "GoldCoin",
                                                                    Optional.of("count")),
                                                            new ReferenceExpression(
                                                                    "hp",
                                                                    Optional.empty())),
                                                    new NarrateAction("Inner."))),
                                    new RandomAction(
                                            0,
                                            List.of(
                                                    new NarrateAction("Skipped."))),
                                    new NarrateAction("Outer after."))),
                    definition,
                    original,
                    Map.of());

            if (roll == 49) {
                var expectedState = new GameState(
                        "entrance",
                        Map.of(
                                "hp", 9,
                                "doorOpen", false,
                                "status", "ready"),
                        Map.of("GoldCoin", 2),
                        original.itemStates(),
                        original.actorStates(),
                        false);

                assertEquals(expectedState, result.state());

                assertEquals(
                        List.of(
                                "Outer before.",
                                "Inner.",
                                "Outer after."),
                        result.outputs());
            } else {
                assertSame(original, result.state());

                assertEquals(
                        List.of("Outer before.", "Outer after."),
                        result.outputs());
            }

            assertEquals(originalSnapshot, original);
            assertEquals(1, generator.calls());
        }
    }

    @Test
    void nestedRuleReceivesEvaluatedCallerArgument() {
        var definition = bindingDefinition("""
            rule outer(amount) chance 100 {
                success {
                    use inner(amount)
                }
                fail {}
            }
            rule inner(increment) chance 100 {
                success {
                    add increment to hp
                    narrate "Inner executed."
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction(
                        "outer",
                        List.of(new LiteralExpression(3))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertEquals(List.of("Inner executed."), result.outputs());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void nestedRuleDoesNotInheritUndeclaredCallerParameters() {
        var definition = bindingDefinition("""
            rule outer(amount, secret) chance 100 {
                success {
                    use inner(amount)
                }
                fail {}
            }
            rule inner(increment) chance 100 {
                success {
                    add secret to hp
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("source", 3);

        var parametersBefore = new LinkedHashMap<>(callerParameters);

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new UseAction(
                                "outer",
                                List.of(
                                        new ReferenceExpression(
                                                "source",
                                                Optional.empty()),
                                        new LiteralExpression(99))),
                        definition,
                        state,
                        callerParameters));

        assertTrue(
                exception.getMessage().contains("secret"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(parametersBefore, callerParameters);
        assertEquals(0, random.calls());
    }

    @Test
    void nestedRuleStateFlowsBackToCallerActionSequence() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    add 3 to hp
                    use inner(hp)
                    add hp to hp
                }
                fail {}
            }
            rule inner(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("outer", List.of()),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 40,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void nestedRuleOutputsAppearAtCallPosition() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    narrate "Outer before."
                    use inner
                    narrate "Outer after."
                }
                fail {}
            }
            rule inner chance 100 {
                success {
                    narrate "Inner first."
                    captain says "Inner second."
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("outer", List.of()),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());

        assertEquals(
                List.of(
                        "Outer before.",
                        "Inner first.",
                        "captain: Inner second.",
                        "Outer after."),
                result.outputs());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void sameParameterNameUsesInnermostBinding() {
        var definition = bindingDefinition("""
            rule outer(amount) chance 100 {
                success {
                    add amount to hp
                    use inner(2)
                    add amount to hp
                }
                fail {}
            }
            rule inner(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("amount", 99);

        var parametersBefore = new LinkedHashMap<>(callerParameters);

        var result = executor.execute(
                new UseAction(
                        "outer",
                        List.of(new LiteralExpression(3))),
                definition,
                state,
                callerParameters);

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 15,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(parametersBefore, callerParameters);
        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void executesUseInsideRandomAndRandomInsideRule() {
        var definition = bindingDefinition("""
            rule outer(amount) chance 100 {
                success {
                    narrate "Outer before."
                    random 50 {
                        use inner(amount)
                    }
                    narrate "Outer after."
                }
                fail {}
            }
            rule inner(increment) chance 50 {
                success {
                    add increment to hp
                    random 100 {
                        narrate "Inner random."
                    }
                }
                fail {
                    narrate "Inner failed."
                }
            }
            """);

        var generator = new RuleSequenceRandom(49, 49);

        var executor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                generator);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new NarrateAction("Before use."),
                                new UseAction(
                                        "outer",
                                        List.of(new LiteralExpression(3))),
                                new NarrateAction("After use."))),
                definition,
                state,
                Map.of());

        var expectedState = new GameState(
                state.currentSceneName(),
                Map.of(
                        "hp", 10,
                        "doorOpen", false,
                        "status", "ready"),
                state.inventory(),
                state.itemStates(),
                state.actorStates(),
                state.finished());

        assertEquals(expectedState, result.state());

        assertEquals(
                List.of(
                        "Before use.",
                        "Outer before.",
                        "Inner random.",
                        "Outer after.",
                        "After use."),
                result.outputs());

        assertEquals(originalSnapshot, state);
        assertEquals(2, generator.calls());
    }
    @Test
    void rejectsDirectRecursiveRuleCall() {
        var definition = bindingDefinition("""
            rule recursive chance 100 {
                success {
                    use recursive
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("recursive", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("Cyclic rule execution"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains(
                        "recursive -> recursive"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsIndirectRecursiveRuleCallWithPath() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    use inner
                }
                fail {}
            }
            rule inner chance 100 {
                success {
                    use outer
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("outer", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("Cyclic rule execution"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains(
                        "outer -> inner -> outer"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void detectsCycleAcrossRandomBlock() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    random 100 {
                        use inner
                    }
                }
                fail {}
            }
            rule inner chance 100 {
                success {
                    random 100 {
                        use outer
                    }
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("outer", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains(
                        "outer -> inner -> outer"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("Cyclic rule execution"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void allowsAcyclicNestedRulesBelowDepthLimit() {
        var originalSnapshot = snapshot(state);

        for (int depth : new int[] {1, 8, 31, 32}) {
            var definition = createRuleChain(depth);

            var result = executor.execute(
                    new UseAction("rule1", List.of()),
                    definition,
                    state,
                    Map.of());

            assertSame(state, result.state());

            assertEquals(
                    List.of("Reached rule" + depth),
                    result.outputs());

            assertEquals(originalSnapshot, state);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void rejectsRuleChainBeyondMaximumDepth() {
        var definition = createRuleChain(33);
        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("rule1", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains(
                        "Maximum rule call depth of 32 exceeded"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("rule1 -> rule2"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("rule32 -> rule33"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void neverFailsWithStackOverflowError() {
        var definition = createRuleChain(1000);
        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                IllegalStateException.class,
                () -> executor.execute(
                        new UseAction("rule1", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains(
                        "Maximum rule call depth of 32 exceeded"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsNullOrBlankRuleNameAtRuntime() {
        var originalSnapshot = snapshot(state);

        for (String ruleName : new String[] {
                null, "", " ", "\t\n"
        }) {
            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction(ruleName, List.of()),
                            definition,
                            state,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains(
                            "Rule name must not be null or blank"),
                    exception.getMessage());

            assertEquals(originalSnapshot, state);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void rejectsBlankRuleParameterNameAtRuntime() {
        var baseDefinition = bindingDefinition("""
            rule change(amount) chance 100 {
                success {
                    add amount to hp
                }
                fail {}
            }
            """);

        var originalRule = baseDefinition.rules().get(0);
        var originalSnapshot = snapshot(state);

        for (String parameterName : List.of("", " ", "\t\n")) {
            var invalidRule = new RuleDefinition(
                    originalRule.name(),
                    List.of(parameterName),
                    originalRule.chance(),
                    originalRule.requires(),
                    originalRule.successActions(),
                    originalRule.failActions());

            var invalidDefinition = withRules(
                    baseDefinition,
                    List.of(invalidRule));

            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction(
                                    "change",
                                    List.of(new LiteralExpression(3))),
                            invalidDefinition,
                            state,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains(
                            "Invalid parameter name"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains("change"),
                    exception.getMessage());

            assertEquals(originalSnapshot, state);
            assertEquals(0, random.calls());
        }
    }

    @Test
    void failedNestedRuleDoesNotExposePartialState() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    add 3 to hp
                    use inner
                }
                fail {}
            }
            rule inner chance 100 {
                success {
                    divide hp by 0
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("source", 3);

        var parametersBefore = new LinkedHashMap<>(callerParameters);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> executor.execute(
                        new UseAction("outer", List.of()),
                        definition,
                        state,
                        callerParameters));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(7, state.variables().get("hp"));
        assertEquals(parametersBefore, callerParameters);
        assertEquals(0, random.calls());
    }

    @Test
    void failedNestedRuleDoesNotExposePartialOutputs() {
        var definition = bindingDefinition("""
            rule outer chance 100 {
                success {
                    narrate "Outer output."
                    use inner
                    narrate "Unreachable output."
                }
                fail {}
            }
            rule inner chance 100 {
                success {
                    narrate "Inner output."
                    divide hp by 0
                }
                fail {}
            }
            """);

        var originalSnapshot = snapshot(state);

        var exception = assertThrows(
                ArithmeticException.class,
                () -> executor.execute(
                        new UseAction("outer", List.of()),
                        definition,
                        state,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("DivideAction"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("hp"),
                exception.getMessage());

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void failedRuleDoesNotModifyCallerParameters() {
        var definition = bindingDefinition("""
            rule outer(amount) chance 100 {
                success {
                    add amount to hp
                    use inner(amount)
                }
                fail {}
            }
            rule inner(amount) chance 100 {
                success {
                    add amount to hp
                    divide hp by 0
                }
                fail {}
            }
            """);

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("amount", 99);
        callerParameters.put("source", 3);
        callerParameters.put("label", "caller");

        var parametersBefore = new LinkedHashMap<>(callerParameters);
        var originalSnapshot = snapshot(state);

        assertThrows(
                ArithmeticException.class,
                () -> executor.execute(
                        new UseAction(
                                "outer",
                                List.of(
                                        new ReferenceExpression(
                                                "source",
                                                Optional.empty()))),
                        definition,
                        state,
                        callerParameters));

        assertEquals(parametersBefore, callerParameters);

        assertEquals(
                List.copyOf(parametersBefore.keySet()),
                List.copyOf(callerParameters.keySet()));

        assertEquals(originalSnapshot, state);
        assertEquals(0, random.calls());
    }

    @Test
    void rejectsProgrammaticRuleArityMismatchBeforeExecution() {
        var definition = bindingDefinition("""
            rule change(amount, bonus) chance 100 {
                success {
                    add amount to hp
                    add bonus to hp
                    narrate "Executed."
                }
                fail {}
            }
            """);

        var argumentLists = List.<List<Expression>>of(
                List.of(
                        new ReferenceExpression(
                                "missingArgument",
                                Optional.empty())),
                List.of(
                        new ReferenceExpression(
                                "missingArgument",
                                Optional.empty()),
                        new LiteralExpression(2),
                        new LiteralExpression(3)));

        var callerParameters = new LinkedHashMap<String, Object>();
        callerParameters.put("source", 5);

        var parametersBefore = new LinkedHashMap<>(callerParameters);
        var originalSnapshot = snapshot(state);

        for (var arguments : argumentLists) {
            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new UseAction("change", arguments),
                            definition,
                            state,
                            callerParameters));

            assertTrue(
                    exception.getMessage().contains(
                            "Invalid argument count"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains("change"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains("expected 2"),
                    exception.getMessage());

            assertTrue(
                    exception.getMessage().contains(
                            "actual " + arguments.size()),
                    exception.getMessage());

            assertEquals(originalSnapshot, state);
            assertEquals(parametersBefore, callerParameters);
            assertEquals(0, random.calls());
        }
    }

    private GameState snapshot(GameState original) {
        return new GameState(
                original.currentSceneName(),
                original.variables(),
                original.inventory(),
                original.itemStates(),
                original.actorStates(),
                original.finished());
    }

    private GameDefinition bindingDefinition(String rules) {
        return new DslParserFacade().parse("""
            vars {
                hp: 7
                doorOpen: false
                status: "ready"
            }
            rules {
                %s
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """.formatted(rules));
    }

    private static final class NoRollRandom extends Random {

        private int calls;

        @Override
        public int nextInt(int bound) {
            calls++;

            throw new AssertionError(
                    "These rule tests must not request a random roll");
        }

        private int calls() {
            return calls;
        }
    }

    private void assertRuleChanceBranch(
            int chance,
            String requires,
            String expectedOutput,
            int... rolls) {

        var definition = bindingDefinition("""
            rule attempt chance %d {
                %s
                success {
                    narrate "Success."
                }
                fail {
                    narrate "Fail."
                }
            }
            """.formatted(chance, requires));

        var generator = new RuleSequenceRandom(rolls);

        var executor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                generator);

        var originalSnapshot = snapshot(state);

        var result = executor.execute(
                new UseAction("attempt", List.of()),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());
        assertEquals(List.of(expectedOutput), result.outputs());
        assertEquals(originalSnapshot, state);
        assertEquals(rolls.length, generator.calls());
    }

    private GameDefinition withRules(
            GameDefinition original,
            List<RuleDefinition> rules) {

        return new GameDefinition(
                original.initPrompt(),
                original.items(),
                original.actors(),
                original.variables(),
                original.start(),
                rules,
                original.world());
    }

    private static final class RuleSequenceRandom extends Random {

        private final int[] rolls;
        private int calls;

        private RuleSequenceRandom(int... rolls) {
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

    private GameDefinition sequenceRuleDefinition() {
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
            rules {
                rule reward(amount) chance 100 {
                    success {
                        narrate "Reward begins."
                        give amount GoldCoin
                        add GoldCoin.count to hp
                        random 50 {
                            consume 1 GoldCoin
                            narrate "Random success."
                        }
                        narrate "Reward ends."
                    }
                    fail {}
                }
            }
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """);
    }

    private GameState sequenceRuleState() {
        return new GameState(
                "entrance",
                Map.of(
                        "hp", 7,
                        "doorOpen", false,
                        "status", "ready"),
                Map.of(),
                Map.of(
                        "GoldCoin",
                        new ItemRuntimeState(
                                "GoldCoin",
                                Map.of("value", 9))),
                Map.of(),
                false);
    }

    private GameDefinition createRuleChain(int depth) {
        var baseDefinition = bindingDefinition("");
        var rules = new ArrayList<RuleDefinition>();

        for (int index = 1; index <= depth; index++) {
            List<GameAction> actions;

            if (index == depth) {
                actions = List.of(
                        new NarrateAction("Reached rule" + index));
            } else {
                actions = List.of(
                        new UseAction(
                                "rule" + (index + 1),
                                List.of()));
            }

            rules.add(new RuleDefinition(
                    "rule" + index,
                    List.of(),
                    100,
                    Optional.empty(),
                    actions,
                    List.of()));
        }

        return new GameDefinition(
                baseDefinition.initPrompt(),
                baseDefinition.items(),
                baseDefinition.actors(),
                baseDefinition.variables(),
                baseDefinition.start(),
                rules,
                baseDefinition.world());
    }
}