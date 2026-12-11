package hu.bodiadam.rpg.engine;

// AI-generated case-study-specific test; disclosure AI-342; output packaging AI-421.

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hu.bodiadam.rpg.dsl.model.GameDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.GameDefinitionSemanticValidator;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class JackAndTheBeanstalkHungarianReplayTest {
    private static final String RESOURCE = "/examples/jack_and_the_beanstalk_hu.dsl";
    private static final List<String> COMMON = List.of("speak_with_mother", "continue_to_market",
            "trade_cow", "plant_beans", "climb_beanstalk", "approach_castle",
            "ask_for_shelter", "enter_great_hall");

    @Test void goldRouteIsReproducible() throws Exception {
        List<String> route = append(COMMON, "hide_from_giant", "take_gold", "cut_stalk_with_gold");
        EngineResult result = assertReplay("arany", route, 69, 12);
        assertTerminal(result, "Hazatérés_az_arannyal");
        assertEquals(1, result.state().inventory().get("Aranyerszény"));
        assertEquals(0, result.state().inventory().getOrDefault("Aranytyúk", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Tehén", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Varázsbab", 0));
    }

    @Test void henRouteIsReproducible() throws Exception {
        List<String> route = append(COMMON, "hide_from_giant", "follow_clucking", "take_hen", "cut_stalk_with_hen");
        EngineResult result = assertReplay("tyúk", route, 69, 13);
        assertTerminal(result, "Hazatérés_a_tyúkkal");
        assertEquals(1, result.state().inventory().get("Aranytyúk"));
        assertEquals(0, result.state().inventory().getOrDefault("Aranyerszény", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Tehén", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Varázsbab", 0));
    }

    @Test void honestRouteIsReproducible() throws Exception {
        EngineResult result = assertReplay("becsületes", List.of("speak_with_mother", "continue_to_market", "refuse_trade", "accept_honest_work"), 69, 5);
        assertTerminal(result, "Új_élet_a_völgyben");
        assertEquals(1, result.state().inventory().get("Tehén"));
        assertEquals(0, result.state().variables().get("cowTraded"));
        assertEquals(0, result.state().inventory().getOrDefault("Varázsbab", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Aranyerszény", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Aranytyúk", 0));
    }

    @Test void capturedRouteIsReproducible() throws Exception {
        EngineResult result = assertReplay("fogság", append(COMMON, "hide_from_giant"), 70, 10);
        assertTerminal(result, "Fogság_a_felhővárban");
        assertEquals(3, result.state().variables().get("giantAlert"));
        assertEquals(0, result.state().inventory().getOrDefault("Aranyerszény", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Aranytyúk", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Tehén", 0));
        assertEquals(0, result.state().inventory().getOrDefault("Varázsbab", 0));
    }

    @Test void giantBoundary69ReachesTreasure() throws Exception {
        assertBoundary(69, "Kincstár");
    }

    @Test void giantBoundary70ReachesCapture() throws Exception {
        assertBoundary(70, "Fogság_a_felhővárban");
    }

    private static void assertBoundary(int draw, String scene) throws Exception {
        FixedRandom random = new FixedRandom(draw);
        Fixture fixture = fixture(random);
        EngineResult result = fixture.engine().start(fixture.definition());
        for (String intent : COMMON) result = execute(fixture, result, intent);
        assertEquals("Az_óriás_asztala", result.state().currentSceneName());
        assertTrue(((Number) result.state().variables().get("keeperTrust")).intValue() >= 2);
        assertTrue(((Number) result.state().variables().get("giantAlert")).intValue() <= 2);
        assertEquals(0, random.calls);
        result = execute(fixture, result, "hide_from_giant");
        assertEquals(1, random.calls);
        assertTrue(random.hideCalled);
        assertEquals(100, random.lastBound);
        assertEquals(scene, result.state().currentSceneName());
        if (draw == 70) assertEquals(3, result.state().variables().get("giantAlert"));
    }

    private static EngineResult assertReplay(String name, List<String> route, int draw, int expectedStatePairs) throws Exception {
        List<EngineResult> first = trace(route, draw);
        List<EngineResult> second = trace(route, draw);
        assertEquals(expectedStatePairs, first.size());
        assertEquals(first, second);
        System.out.printf("Magyar újrajátszás (%s): %d állapotpár ellenőrizve.%n", name, first.size());
        return first.get(first.size() - 1);
    }

    private static List<EngineResult> trace(List<String> route, int draw) throws Exception {
        FixedRandom random = new FixedRandom(draw);
        Fixture fixture = fixture(random);
        List<EngineResult> trace = new ArrayList<>();
        EngineResult result = fixture.engine().start(fixture.definition());
        trace.add(result);
        for (String intent : route) {
            assertTrue(result.availableIntents().stream().anyMatch(i -> i.name().equals(intent)));
            result = execute(fixture, result, intent);
            trace.add(result);
        }
        assertEquals(route.contains("hide_from_giant") ? 1 : 0, random.calls);
        return trace;
    }

    private static EngineResult execute(Fixture fixture, EngineResult result, String intent) {
        return fixture.engine().executeIntent(fixture.definition(), result.state(), intent);
    }

    private static void assertTerminal(EngineResult result, String scene) {
        assertEquals(scene, result.state().currentSceneName());
        assertTrue(result.finished());
        assertTrue(result.state().finished());
        assertTrue(result.availableIntents().isEmpty());
    }

    private static List<String> append(List<String> prefix, String... suffix) {
        List<String> route = new ArrayList<>(prefix);
        route.addAll(List.of(suffix));
        return route;
    }

    private static Fixture fixture(RandomGenerator random) throws Exception {
        String source;
        try (var input = JackAndTheBeanstalkHungarianReplayTest.class.getResourceAsStream(RESOURCE)) {
            assertNotNull(input, "Missing resource: " + RESOURCE);
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        var parser = new DslParserFacade();
        var program = parser.parseTree(source);
        GameDefinition definition = parser.build(program);
        var validation = new GameDefinitionSemanticValidator().validate(program, definition);
        assertTrue(validation.diagnostics().isEmpty(), () -> "Unexpected diagnostics: " + validation.diagnostics());
        var expression = new ExpressionEvaluator();
        var conditions = new ConditionEvaluator(expression);
        var executor = new ActionExecutor(expression, conditions, random);
        return new Fixture(definition, new GameEngine(new GameStateFactory(), executor, conditions, random));
    }

    private record Fixture(GameDefinition definition, GameEngine engine) {}

    private static final class FixedRandom extends Random {
        private final int hideDraw;
        private int lastBound;
        private int calls;
        private boolean hideCalled;
        private FixedRandom(int hideDraw) { this.hideDraw = hideDraw; }
        @Override public int nextInt(int bound) {
            lastBound = bound;
            assertEquals(100, bound);
            calls++;
            hideCalled = true;
            return hideDraw;
        }
    }
}
