package hu.bodiadam.rpg.engine;

import static org.junit.jupiter.api.Assertions.*;

import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.GameDefinitionSemanticValidator;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LongExampleGameEngineTest {

    @Test
    void longExampleParsesValidatesAndStarts() throws Exception {
        String source;

        try (var input = getClass().getResourceAsStream(
                "/examples/long_example.dsl")) {
            assertNotNull(input, "Missing resource: /examples/long_example.dsl");
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        var parser = new DslParserFacade();
        var program = parser.parseTree(source);
        var definition = parser.build(program);

        var validator = new GameDefinitionSemanticValidator();
        var validation = validator.validate(program, definition);

        assertTrue(
                validation.diagnostics().isEmpty(),
                () -> "Unexpected diagnostics: " + validation.diagnostics());

        var random = new Random(0);
        var expressionEvaluator = new ExpressionEvaluator();
        var conditionEvaluator = new ConditionEvaluator(expressionEvaluator);
        var actionExecutor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                random);
        var engine = new GameEngine(
                new GameStateFactory(),
                actionExecutor,
                conditionEvaluator,
                random);

        var result = engine.start(definition);
        assertEquals(
                java.util.List.of(
                        "Rainwater collects in the ruts before the gate.",
                        "captain: Ashenfall closes early. Speak clearly."),
                result.outputs());

        assertEquals("north_gate", result.state().currentSceneName());
        assertFalse(result.finished());
        assertFalse(result.state().finished());

        assertEquals(8, result.state().inventory().get("GoldCoin"));
        assertEquals(2, result.state().inventory().get("HealingPotion"));
        assertEquals(1, result.state().inventory().get("Ration"));
        assertEquals(1, result.state().inventory().get("RustKnife"));

        assertEquals(
                java.util.List.of(
                        "persuade_entry",
                        "bribe_entry",
                        "sneak_away"),
                result.availableIntents().stream()
                        .map(intent -> intent.name())
                        .toList());
    }

    @Test
    void longExampleCanReachEndingThroughDeterministicIntentSequence() throws Exception {
        String source;

        try (var input = getClass().getResourceAsStream(
                "/examples/long_example.dsl")) {
            assertNotNull(input, "Missing resource: /examples/long_example.dsl");
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        var parser = new DslParserFacade();
        var program = parser.parseTree(source);
        var definition = parser.build(program);

        var validator = new GameDefinitionSemanticValidator();
        var validation = validator.validate(program, definition);

        assertTrue(
                validation.diagnostics().isEmpty(),
                () -> "Unexpected diagnostics: " + validation.diagnostics());

        var random = new AlwaysZeroRandom();
        var expressionEvaluator = new ExpressionEvaluator();
        var conditionEvaluator = new ConditionEvaluator(expressionEvaluator);
        var actionExecutor = new ActionExecutor(
                expressionEvaluator,
                conditionEvaluator,
                random);
        var engine = new GameEngine(
                new GameStateFactory(),
                actionExecutor,
                conditionEvaluator,
                random);

        var result = engine.start(definition);
        var initialState = result.state();
        var initialVariables = new java.util.LinkedHashMap<>(initialState.variables());
        var initialInventory = new java.util.LinkedHashMap<>(initialState.inventory());
        var outputs = new java.util.ArrayList<>(result.outputs());

        var intentNames = java.util.List.of(
                "persuade_entry",
                "go_archive",
                "persuade_scholar",
                "enter_archive",
                "search_ruin_maps",
                "leave_archive",
                "return_square",
                "go_outer_alley",
                "ask_routes",
                "go_canal_dock",
                "pay_passage",
                "enter_sewer",
                "force_gate",
                "seek_moon_path",
                "steal_relic",
                "take_to_upper",
                "leave_upper",
                "abandon_city");

        for (String intentName : intentNames) {
            var availableNames = result.availableIntents().stream()
                    .map(intent -> intent.name())
                    .toList();

            assertTrue(
                    availableNames.contains(intentName),
                    "Intent '%s' is unavailable in scene '%s'. Available: %s"
                            .formatted(
                                    intentName,
                                    result.state().currentSceneName(),
                                    availableNames));

            var previousState = result.state();
            var previousVariables = new java.util.LinkedHashMap<>(
                    previousState.variables());
            var previousInventory = new java.util.LinkedHashMap<>(
                    previousState.inventory());
            var previousItemStates = new java.util.LinkedHashMap<>(
                    previousState.itemStates());
            var previousActorStates = new java.util.LinkedHashMap<>(
                    previousState.actorStates());
            String previousScene = previousState.currentSceneName();
            boolean previousFinished = previousState.finished();

            result = engine.executeIntent(
                    definition,
                    previousState,
                    intentName);

            outputs.addAll(result.outputs());

            assertEquals(previousScene, previousState.currentSceneName());
            assertEquals(previousFinished, previousState.finished());
            assertEquals(previousVariables, previousState.variables());
            assertEquals(previousInventory, previousState.inventory());
            assertEquals(previousItemStates, previousState.itemStates());
            assertEquals(previousActorStates, previousState.actorStates());
        }

        assertEquals("ending_departure", result.state().currentSceneName());
        assertTrue(result.finished());
        assertTrue(result.state().finished());
        assertTrue(result.availableIntents().isEmpty());

        assertEquals(6, result.state().inventory().get("GoldCoin"));
        assertEquals(1, result.state().inventory().get("ArchiveKey"));
        assertEquals(1, result.state().inventory().get("SewerMap"));
        assertEquals(1, result.state().inventory().get("MoonRelic"));
        assertEquals(2, result.state().inventory().get("HealingPotion"));
        assertEquals(1, result.state().inventory().get("Ration"));
        assertEquals(1, result.state().inventory().get("RustKnife"));

        assertEquals(1, result.state().variables().get("trust"));

        assertTrue(outputs.contains(
                "Hidden among old engineering plans is a marked tunnel grid."));
        assertTrue(outputs.contains(
                "The relic is colder than stone should be."));
        assertEquals(
                "At dawn the road looks almost innocent.",
                outputs.get(outputs.size() - 1));

        assertEquals("north_gate", initialState.currentSceneName());
        assertFalse(initialState.finished());
        assertEquals(initialVariables, initialState.variables());
        assertEquals(initialInventory, initialState.inventory());

        assertTrue(
                random.calls() > 0,
                "The playthrough must exercise production chance evaluation.");
    }


    private static final class AlwaysZeroRandom extends Random {

        private int calls;

        @Override
        public int nextInt(int bound) {
            assertEquals(100, bound);
            calls++;
            return 0;
        }

        int calls() {
            return calls;
        }
    }
}