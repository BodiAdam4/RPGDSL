package hu.bodiadam.rpg.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.GameDefinitionSemanticValidator;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class JackAndTheBeanstalkGameEngineTest {

    private static final String RESOURCE =
            "/examples/jack_and_the_beanstalk.dsl";

    @Test
    void caseStudyParsesValidatesAndStarts() throws Exception {
        var fixture = loadFixture(new AlwaysZeroRandom());
        var result = fixture.engine().start(fixture.definition());

        assertEquals("cottage_morning", result.state().currentSceneName());
        assertFalse(result.finished());
        assertEquals(
                List.of("FamilyCow", "Axe", "Bread"),
                result.state().inventory().keySet().stream().toList());
        assertEquals(1, result.state().inventory().get("FamilyCow"));
        assertEquals(1, result.state().inventory().get("Axe"));
        assertEquals(1, result.state().inventory().get("Bread"));
        assertEquals(
                List.of("speak_with_mother", "inspect_cottage"),
                intentNames(result));
        assertTrue(result.outputs().contains(
                "Morning finds the cottage colder than the road outside."));
        assertEquals(18, fixture.definition().world().scenes().size());
    }

    @Test
    void goldRouteReachesGoldEnding() throws Exception {
        var fixture = loadFixture(new AlwaysZeroRandom());
        var result = play(
                fixture,
                List.of(
                        "speak_with_mother",
                        "continue_to_market",
                        "trade_cow",
                        "plant_beans",
                        "climb_beanstalk",
                        "approach_castle",
                        "ask_for_shelter",
                        "enter_great_hall",
                        "hide_from_giant",
                        "take_gold",
                        "cut_stalk_with_gold"));

        assertFinishedAt(result, "ending_gold");
        assertEquals(1, result.state().inventory().get("GoldPouch"));
        assertFalse(result.state().inventory().containsKey("FamilyCow"));
        assertFalse(result.state().inventory().containsKey("MagicBean"));
        assertFalse(result.state().inventory().containsKey("GoldenHen"));
        assertEquals(1, result.state().variables().get("cowTraded"));
        assertEquals(1, result.state().variables().get("beansPlanted"));
        assertTrue(result.outputs().contains(
                "The giant falls with the severed vine into the cloud below."));
    }

    @Test
    void goldenHenRouteReachesHenEnding() throws Exception {
        var fixture = loadFixture(new AlwaysZeroRandom());
        var result = play(
                fixture,
                List.of(
                        "speak_with_mother",
                        "continue_to_market",
                        "trade_cow",
                        "plant_beans",
                        "climb_beanstalk",
                        "approach_castle",
                        "ask_for_shelter",
                        "enter_great_hall",
                        "hide_from_giant",
                        "follow_clucking",
                        "take_hen",
                        "cut_stalk_with_hen"));

        assertFinishedAt(result, "ending_hen");
        assertEquals(1, result.state().inventory().get("GoldenHen"));
        assertFalse(result.state().inventory().containsKey("GoldPouch"));
        assertFalse(result.state().inventory().containsKey("FamilyCow"));
        assertFalse(result.state().inventory().containsKey("MagicBean"));
    }

    @Test
    void honestRouteKeepsCowAndReachesHonestEnding() throws Exception {
        var fixture = loadFixture(new AlwaysZeroRandom());
        var result = play(
                fixture,
                List.of(
                        "speak_with_mother",
                        "continue_to_market",
                        "refuse_trade",
                        "accept_honest_work"));

        assertFinishedAt(result, "ending_honest");
        assertEquals(1, result.state().inventory().get("FamilyCow"));
        assertFalse(result.state().inventory().containsKey("MagicBean"));
        assertFalse(result.state().inventory().containsKey("GoldPouch"));
        assertFalse(result.state().inventory().containsKey("GoldenHen"));
        assertEquals(0, result.state().variables().get("cowTraded"));
        assertEquals(3, result.state().variables().get("familyTrust"));
    }

    @Test
    void failedHidingReachesCapturedEndingWithoutTreasure() throws Exception {
        var fixture = loadFixture(new AlwaysNinetyNineRandom());
        var result = play(
                fixture,
                List.of(
                        "speak_with_mother",
                        "continue_to_market",
                        "trade_cow",
                        "plant_beans",
                        "climb_beanstalk",
                        "approach_castle",
                        "ask_for_shelter",
                        "enter_great_hall",
                        "hide_from_giant"));

        assertFinishedAt(result, "ending_captured");
        assertFalse(result.state().inventory().containsKey("GoldPouch"));
        assertFalse(result.state().inventory().containsKey("GoldenHen"));
        assertEquals(3, result.state().variables().get("giantAlert"));
    }

    private static EngineResult play(
            Fixture fixture,
            List<String> route) {
        var result = fixture.engine().start(fixture.definition());

        for (String intentName : route) {
            assertTrue(
                    intentNames(result).contains(intentName),
                    "Intent '%s' is unavailable in scene '%s'. Available: %s"
                            .formatted(
                                    intentName,
                                    result.state().currentSceneName(),
                                    intentNames(result)));

            var previous = result.state();
            var previousVariables = new LinkedHashMap<>(previous.variables());
            var previousInventory = new LinkedHashMap<>(previous.inventory());
            var previousItems = new LinkedHashMap<>(previous.itemStates());
            var previousActors = new LinkedHashMap<>(previous.actorStates());
            String previousScene = previous.currentSceneName();
            boolean previousFinished = previous.finished();

            result = fixture.engine().executeIntent(
                    fixture.definition(),
                    previous,
                    intentName);

            assertEquals(previousScene, previous.currentSceneName());
            assertEquals(previousFinished, previous.finished());
            assertEquals(previousVariables, previous.variables());
            assertEquals(previousInventory, previous.inventory());
            assertEquals(previousItems, previous.itemStates());
            assertEquals(previousActors, previous.actorStates());
        }

        return result;
    }

    private static Fixture loadFixture(RandomGenerator random) throws Exception {
        String source;

        try (var input = JackAndTheBeanstalkGameEngineTest.class
                .getResourceAsStream(RESOURCE)) {
            assertNotNull(input, "Missing resource: " + RESOURCE);
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        var parser = new DslParserFacade();
        var program = parser.parseTree(source);
        GameDefinition definition = parser.build(program);
        var validation = new GameDefinitionSemanticValidator()
                .validate(program, definition);

        assertTrue(
                validation.diagnostics().isEmpty(),
                () -> "Unexpected diagnostics: " + validation.diagnostics());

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

        return new Fixture(definition, engine);
    }

    private static List<String> intentNames(EngineResult result) {
        return result.availableIntents().stream()
                .map(intent -> intent.name())
                .toList();
    }

    private static void assertFinishedAt(
            EngineResult result,
            String sceneName) {
        assertEquals(sceneName, result.state().currentSceneName());
        assertTrue(result.finished());
        assertTrue(result.state().finished());
        assertTrue(result.availableIntents().isEmpty());
    }

    private record Fixture(
            GameDefinition definition,
            GameEngine engine) {
    }

    private static final class AlwaysZeroRandom extends Random {

        @Override
        public int nextInt(int bound) {
            assertEquals(100, bound);
            return 0;
        }
    }

    private static final class AlwaysNinetyNineRandom extends Random {

        @Override
        public int nextInt(int bound) {
            assertEquals(100, bound);
            return 99;
        }
    }
}
