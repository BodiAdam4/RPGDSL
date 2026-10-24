package hu.bodiadam.rpg.engine;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.model.action.*;
import hu.bodiadam.rpg.dsl.model.expression.LiteralExpression;
import hu.bodiadam.rpg.dsl.model.expression.ReferenceExpression;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.runtime.GameState;

import java.util.*;
import java.util.random.RandomGenerator;

import hu.bodiadam.rpg.runtime.ItemRuntimeState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ActionExecutorOutputTest {

    private final ExpressionEvaluator expressionEvaluator = new ExpressionEvaluator();
    private final ConditionEvaluator conditionEvaluator = new ConditionEvaluator(expressionEvaluator);

    private final GameState state = new GameState(
            "entrance",
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            false);

    private final GameDefinition definition =
            new DslParserFacade().parse("""
                world { scenes {
                    scene entrance {
                        description: "Entrance"
                    }
                } }
                """);

    private final RandomGenerator randomGenerator = new RandomGenerator() {
        @Override
        public long nextLong() {
            throw new AssertionError("Output actions must not use randomness");
        }
    };

    private final ActionExecutor executor = new ActionExecutor(
            new ExpressionEvaluator(),
            conditionEvaluator,
            randomGenerator);

    @Test
    void rejectsNullStateInActionExecutionResult() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ActionExecutionResult(null, List.of()));
    }

    @Test
    void rejectsNullOrNullContainingOutputs() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ActionExecutionResult(state, null));

        var outputs = new ArrayList<String>();
        outputs.add("First output");
        outputs.add(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> new ActionExecutionResult(state, outputs));
    }

    @Test
    void copiesOutputsDefensively() {
        var outputs = new ArrayList<>(
                List.of("First output", "Second output"));

        var result = new ActionExecutionResult(state, outputs);

        outputs.set(0, "Changed output");
        outputs.add("Third output");

        assertEquals(
                List.of("First output", "Second output"),
                result.outputs());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().add("Another output"));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().set(0, "Changed output"));
    }

    @Test
    void rejectsNullRandomGeneratorDependency() {
        var expressionEvaluator = new ExpressionEvaluator();

        assertThrows(
                NullPointerException.class,
                () -> new ActionExecutor(
                        expressionEvaluator,
                        new ConditionEvaluator(expressionEvaluator),
                        null));
    }

    @Test
    void narrateProducesExactTextWithoutChangingState() {
        String text = "  Belépsz a terembe.\nCsend van.  ";

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("amount", 3);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var definitionBefore = new DslParserFacade().parse("""
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """);

        var result = executor.execute(
                new NarrateAction(text),
                definition,
                state,
                parameters);

        assertEquals(List.of(text), result.outputs());
        assertSame(state, result.state());
        assertEquals(definitionBefore, definition);
        assertEquals(parametersBefore, parameters);
    }

    @Test
    void narratePreservesEmptyText() {
        var result = executor.execute(
                new NarrateAction(""),
                definition,
                state,
                Map.of());

        assertEquals(List.of(""), result.outputs());
        assertSame(state, result.state());
    }

    @Test
    void saysProducesStableSpeakerPrefixWithoutChangingState() {
        String text = "  Állj!\nKi vagy?  ";

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("amount", 3);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var definitionBefore = new DslParserFacade().parse("""
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """);

        var result = executor.execute(
                new SaysAction("captain", text),
                definition,
                state,
                parameters);

        assertEquals(
                List.of("captain: " + text),
                result.outputs());

        assertSame(state, result.state());
        assertEquals(definitionBefore, definition);
        assertEquals(parametersBefore, parameters);
    }

    @Test
    void rejectsNullNarrationText() {
        assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new NarrateAction(null),
                        definition,
                        state,
                        Map.of()));
    }

    @Test
    void rejectsNullOrBlankSpeaker() {
        for (String speaker : new String[] {
                null, "", " ", "\t\n"
        }) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new SaysAction(speaker, "Állj!"),
                            definition,
                            state,
                            Map.of()));
        }
    }

    @Test
    void rejectsNullSpeechText() {
        assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new SaysAction("captain", null),
                        definition,
                        state,
                        Map.of()));
    }

    @Test
    void zeroChanceSkipsWithoutCallingRandomGenerator() {
        var random = new SequenceRandom();

        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var result = executor.execute(
                new RandomAction(
                        0,
                        List.of(new NarrateAction("Executed"))),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(0, random.calls());
    }

    @Test
    void hundredChanceExecutesWithoutCallingRandomGenerator() {
        var random = new SequenceRandom();

        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(new NarrateAction("Executed"))),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());
        assertEquals(List.of("Executed"), result.outputs());
        assertEquals(0, random.calls());
    }

    @Test
    void rollBelowChanceExecutesBlock() {
        var random = new SequenceRandom(49);

        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var result = executor.execute(
                new RandomAction(
                        50,
                        List.of(new NarrateAction("Executed"))),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());
        assertEquals(List.of("Executed"), result.outputs());
        assertEquals(1, random.calls());
    }

    @Test
    void rollEqualToChanceSkipsBlock() {
        var random = new SequenceRandom(50);

        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator,  random);

        var result = executor.execute(
                new RandomAction(
                        50,
                        List.of(new NarrateAction("Executed"))),
                definition,
                state,
                Map.of());

        assertSame(state, result.state());
        assertTrue(result.outputs().isEmpty());
        assertEquals(1, random.calls());
    }

    @Test
    void rejectsChanceBelowZeroOrAboveHundred() {
        for (int chance : new int[] {-1, 101}) {
            var random = new SequenceRandom();

            var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

            var exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> executor.execute(
                            new RandomAction(
                                    chance,
                                    List.of(new NarrateAction("Executed"))),
                            definition,
                            state,
                            Map.of()));

            assertTrue(
                    exception.getMessage().contains(
                            Integer.toString(chance)),
                    exception.getMessage());

            assertEquals(0, random.calls());
        }
    }

    @Test
    void emptySuccessfulRandomBlockIsNoOp() {
        for (int chance : new int[] {100, 50}) {
            var random = chance == 100
                    ? new SequenceRandom()
                    : new SequenceRandom(49);

            var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

            var result = executor.execute(
                    new RandomAction(chance, List.of()),
                    definition,
                    state,
                    Map.of());

            assertSame(state, result.state());
            assertTrue(result.outputs().isEmpty());
            assertEquals(chance == 100 ? 0 : 1, random.calls());
        }
    }

    @Test
    void executesRandomActionsInDeclarationOrder() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new AddAction(
                                        new LiteralExpression(3),
                                        sequenceReference("hp")),
                                new MultiplyAction(
                                        sequenceReference("hp"),
                                        new LiteralExpression(2)))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(20, result.state().variables().get("hp"));
        assertTrue(result.outputs().isEmpty());
        assertEquals(0, random.calls());
        assertEquals(randomSequenceState(), original);
    }

    @Test
    void passesUpdatedStateToNextNestedAction() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new GiveAction(
                                        Optional.of(new LiteralExpression(3)),
                                        "GoldCoin"),
                                new AddAction(
                                        sequenceReference("GoldCoin.count"),
                                        sequenceReference("hp")),
                                new ConsumeAction(
                                        sequenceReference("GoldCoin.count"),
                                        "GoldCoin"),
                                new GiveAction(
                                        Optional.of(sequenceReference("hp")),
                                        "GoldCoin"))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(10, result.state().variables().get("hp"));
        assertEquals(
                Map.of("GoldCoin", 10),
                result.state().inventory());

        assertEquals(original.itemStates(), result.state().itemStates());
        assertTrue(result.outputs().isEmpty());
        assertEquals(0, random.calls());
        assertEquals(randomSequenceState(), original);
    }

    @Test
    void collectsNarrationAndSpeechInDeclarationOrder() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new NarrateAction("First"),
                                new SaysAction("captain", "Second"),
                                new NarrateAction("Third"))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(
                List.of("First", "captain: Second", "Third"),
                result.outputs());

        assertSame(original, result.state());
        assertEquals(0, random.calls());
    }

    @Test
    void executesNestedRandomActionsWithControlledRolls() {
        var random = new SequenceRandom(49, 29);
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        50,
                        List.of(
                                new NarrateAction("Outer before"),
                                new RandomAction(
                                        30,
                                        List.of(
                                                new NarrateAction("Inner"),
                                                new RandomAction(
                                                        0,
                                                        List.of(
                                                                new NarrateAction(
                                                                        "Skipped"))),
                                                new RandomAction(
                                                        100,
                                                        List.of(
                                                                new NarrateAction(
                                                                        "Deep"))))),
                                new NarrateAction("Outer after"))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(
                List.of(
                        "Outer before",
                        "Inner",
                        "Deep",
                        "Outer after"),
                result.outputs());

        assertSame(original, result.state());
        assertEquals(2, random.calls());
    }

    @Test
    void skipsOnlyTheFailedNestedRandomBlock() {
        var random = new SequenceRandom(49, 30);
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        50,
                        List.of(
                                new NarrateAction("Outer before"),
                                new RandomAction(
                                        30,
                                        List.of(
                                                new NarrateAction("Skipped"),
                                                new AddAction(
                                                        new LiteralExpression(100),
                                                        sequenceReference("hp")),
                                                new RandomAction(
                                                        50,
                                                        List.of(
                                                                new NarrateAction(
                                                                        "Not reached"))))),
                                new AddAction(
                                        new LiteralExpression(1),
                                        sequenceReference("hp")),
                                new NarrateAction("Outer after"))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(
                List.of("Outer before", "Outer after"),
                result.outputs());

        assertEquals(8, result.state().variables().get("hp"));
        assertEquals(2, random.calls());
        assertEquals(randomSequenceState(), original);
    }

    @Test
    void mixedRandomBlockReturnsFinalStateAndAllOutputs() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var parameters = new LinkedHashMap<String, Object>();
        parameters.put("amount", 3);

        var parametersBefore = new LinkedHashMap<>(parameters);

        var definitionBefore =
                new DslParserFacade().parse(randomSequenceDsl());

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new NarrateAction("Start"),
                                new GiveAction(
                                        Optional.of(sequenceReference("amount")),
                                        "GoldCoin"),
                                new AddAction(
                                        sequenceReference("GoldCoin.count"),
                                        sequenceReference("hp")),
                                new SaysAction("captain", "Received"),
                                new ConsumeAction(
                                        new LiteralExpression(1),
                                        "GoldCoin"),
                                new NarrateAction("End"))),
                randomSequenceDefinition,
                original,
                parameters);

        assertEquals(
                List.of("Start", "captain: Received", "End"),
                result.outputs());

        var expectedVariables =
                new LinkedHashMap<>(original.variables());
        expectedVariables.put("hp", 10);

        var expectedState = new GameState(
                original.currentSceneName(),
                expectedVariables,
                Map.of("GoldCoin", 2),
                original.itemStates(),
                original.actorStates(),
                original.finished());

        assertEquals(expectedState, result.state());
        assertEquals(randomSequenceState(), original);
        assertEquals(parametersBefore, parameters);
        assertEquals(definitionBefore, randomSequenceDefinition);
        assertEquals(0, random.calls());
    }

    @Test
    void failedNestedActionDoesNotExposePartialState() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var exception = assertThrows(
                ArithmeticException.class,
                () -> executor.execute(
                        new RandomAction(
                                100,
                                List.of(
                                        new AddAction(
                                                new LiteralExpression(3),
                                                sequenceReference("hp")),
                                        new DivideAction(
                                                sequenceReference("hp"),
                                                new LiteralExpression(0)))),
                        randomSequenceDefinition,
                        original,
                        Map.of()));

        assertTrue(exception.getMessage().contains("DivideAction"));
        assertTrue(exception.getMessage().contains("hp"));

        assertEquals(randomSequenceState(), original);
        assertEquals(7, original.variables().get("hp"));
        assertEquals(0, random.calls());
    }

    @Test
    void failedNestedActionDoesNotExposePartialOutputs() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        assertThrows(
                ArithmeticException.class,
                () -> executor.execute(
                        new RandomAction(
                                100,
                                List.of(
                                        new NarrateAction("Partial output"),
                                        new DivideAction(
                                                sequenceReference("hp"),
                                                new LiteralExpression(0)))),
                        randomSequenceDefinition,
                        original,
                        Map.of()));

        assertEquals(randomSequenceState(), original);
        assertEquals(0, random.calls());
    }

    @Test
    void returnedOutputsAreImmutable() {
        var random = new SequenceRandom();
        var executor = new ActionExecutor(expressionEvaluator, conditionEvaluator, random);

        var original = randomSequenceState();

        var result = executor.execute(
                new RandomAction(
                        100,
                        List.of(
                                new NarrateAction("First"),
                                new SaysAction("captain", "Second"))),
                randomSequenceDefinition,
                original,
                Map.of());

        assertEquals(
                List.of("First", "captain: Second"),
                result.outputs());

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().add("Third"));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().set(0, "Changed"));

        assertThrows(
                UnsupportedOperationException.class,
                () -> result.outputs().remove(0));

        assertEquals(
                List.of("First", "captain: Second"),
                result.outputs());

        assertSame(original, result.state());
    }

    @Test
    void rejectsNullNestedAction() {
        var actions = new ArrayList<GameAction>();
        actions.add(new NarrateAction("First"));
        actions.add(null);

        assertThrows(
                NullPointerException.class,
                () -> new RandomAction(100, actions));
    }

    @Test
    void keepsGoToUnsupported() {
        var random = new SequenceRandom();

        var executor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                random);

        var original = randomSequenceState();

        var exception = assertThrows(
                IllegalArgumentException.class,
                () -> executor.execute(
                        new GoToAction("entrance"),
                        randomSequenceDefinition,
                        original,
                        Map.of()));

        assertTrue(
                exception.getMessage().contains("Unsupported action type"),
                exception.getMessage());

        assertTrue(
                exception.getMessage().contains("GoToAction"),
                exception.getMessage());

        assertEquals(randomSequenceState(), original);
        assertEquals(0, random.calls());
    }

    private static final class SequenceRandom extends Random {

        private final int[] rolls;
        private int calls;

        private SequenceRandom(int... rolls) {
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

    private final GameDefinition randomSequenceDefinition =
            new DslParserFacade().parse(randomSequenceDsl());

    private String randomSequenceDsl() {
        return """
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
            world { scenes {
                scene entrance {
                    description: "Entrance"
                }
            } }
            """;
    }

    private GameState randomSequenceState() {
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

    private ReferenceExpression sequenceReference(String path) {
        int separator = path.indexOf('.');

        if (separator < 0) {
            return new ReferenceExpression(
                    path, Optional.empty());
        }

        return new ReferenceExpression(
                path.substring(0, separator),
                Optional.of(path.substring(separator + 1)));
    }
}