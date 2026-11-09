package hu.bodiadam.rpg.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

import hu.bodiadam.rpg.api.DslValidationService;
import hu.bodiadam.rpg.api.ValidationOutcome;
import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import hu.bodiadam.rpg.dsl.validation.DiagnosticSeverity;
import hu.bodiadam.rpg.engine.*;
import hu.bodiadam.rpg.runtime.GameSession;
import hu.bodiadam.rpg.runtime.GameSessionStore;
import hu.bodiadam.rpg.runtime.GameState;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.lang.reflect.RecordComponent;
import java.util.*;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class GameServiceTest {

    private static final String SOURCE = """
            vars { hp: 7 }
            items {
                stackable item GoldCoin { description: "Coin" value: 1 }
            }
            world {
                scenes {
                    scene entrance {
                        description: "Entrance"
                        intents {
                            intent look { description: "Look around" }
                            intent wait_here { description: "Wait here" }
                        }
                        on look chance 100 { success {} fail {} }
                        on wait_here chance 100 { success {} fail {} }
                    }
                }
            }
            """;

    private final DslValidationService validationService = mock(DslValidationService.class);
    private final GameEngine gameEngine = mock(GameEngine.class);
    private final GameSessionStore sessionStore = mock(GameSessionStore.class);
    private final GameService service = new GameService(
            validationService, gameEngine, sessionStore);

    private final varFixture fixture = new varFixture();

    @Test
    void startRejectsNullOrBlankSourceBeforeValidation() {
        assertThrows(IllegalArgumentException.class, () -> service.start(null));
        assertThrows(IllegalArgumentException.class, () -> service.start(""));
        assertThrows(IllegalArgumentException.class, () -> service.start(" \t\n"));

        verifyNoInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void startRejectsInvalidDslAndDoesNotStartOrPersist() {
        var diagnostic = new Diagnostic(
                1, 1, DiagnosticSeverity.ERROR, "INVALID_SOURCE", "Invalid DSL");

        when(validationService.validate(SOURCE))
                .thenReturn(ValidationOutcome.invalid(List.of(diagnostic)));

        var error = assertThrows(
                GameApplicationException.class,
                () -> service.start(SOURCE));

        assertEquals(GameErrorCode.INVALID_DSL, error.errorCode());
        assertEquals(List.of(diagnostic), error.diagnostics());
        verify(validationService).validate(SOURCE);
        verifyNoInteractions(gameEngine, sessionStore);
    }

    @Test
    void startCallsValidationEngineAndSaveInOrder() {
        stubSuccessfulStart(List.of());

        service.start(SOURCE);

        var order = inOrder(validationService, gameEngine, sessionStore);
        order.verify(validationService).validate(SOURCE);
        order.verify(gameEngine).start(same(fixture.definition));
        order.verify(sessionStore).create(any(GameSession.class));
        verifyNoMoreInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void startPersistsUuidDefinitionAndEngineState() {
        stubSuccessfulStart(List.of());

        var result = service.start(SOURCE);

        var captor = ArgumentCaptor.forClass(GameSession.class);
        verify(sessionStore).create(captor.capture());
        var saved = captor.getValue();

        assertNotNull(saved.id());
        assertEquals(saved.id(), result.sessionId());
        assertSame(fixture.definition, saved.definition());
        assertSame(fixture.state, saved.state());
    }

    @Test
    void startExposesOutputsAvailableIntentsVisibleStateAndDiagnostics() {
        var diagnostic = mock(Diagnostic.class);
        var diagnostics = new ArrayList<>(List.of(diagnostic));
        stubSuccessfulStart(diagnostics);

        var result = service.start(SOURCE);

        diagnostics.clear();
        assertEquals(List.of("First output", "Second output"), result.outputs());
        assertEquals(
                List.of(
                        new AvailableIntentResult("look", "Look around"),
                        new AvailableIntentResult("wait_here", "Wait here")),
                result.availableIntents());
        assertEquals("entrance", result.currentSceneName());
        assertEquals(Map.of("GoldCoin", 3), result.inventory());
        assertFalse(result.finished());
        assertEquals(List.of(diagnostic), result.diagnostics());

        assertThrows(UnsupportedOperationException.class, () -> result.outputs().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.availableIntents().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.inventory().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.diagnostics().clear());
    }

    @Test
    void startDoesNotExposeVariablesRuntimePropertiesOrSource() {
        stubSuccessfulStart(List.of());

        var result = service.start(SOURCE);

        assertEquals(
                List.of(
                        "sessionId", "outputs", "availableIntents", "currentSceneName",
                        "inventory", "finished", "diagnostics"),
                Arrays.stream(result.getClass().getRecordComponents())
                        .map(RecordComponent::getName)
                        .toList());
    }

    @Test
    void startDoesNotReturnResultWhenSaveNewFails() {
        stubSuccessfulStart(List.of());
        var failure = new IllegalStateException("Store rejected session");
        doThrow(failure).when(sessionStore).create(any(GameSession.class));

        var thrown = assertThrows(IllegalStateException.class, () -> service.start(SOURCE));

        assertSame(failure, thrown);
        var order = inOrder(validationService, gameEngine, sessionStore);
        order.verify(validationService).validate(SOURCE);
        order.verify(gameEngine).start(same(fixture.definition));
        order.verify(sessionStore).create(any(GameSession.class));
        verifyNoMoreInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void startDoesNotPersistWhenEngineFails() {
        stubSuccessfulStart(List.of());
        var failure = new IllegalStateException("Engine start failed");
        when(gameEngine.start(same(fixture.definition))).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.start(SOURCE)));

        verifyNoInteractions(sessionStore);
    }

    @Test
    void startGameResultCopiesMutableCollections() {
        var outputs = new ArrayList<>(List.of("Output"));
        var intent = new AvailableIntentResult("look", "Look around");
        var intents = new ArrayList<>(List.of(intent));
        var inventory = new LinkedHashMap<>(Map.of("GoldCoin", 3));
        var diagnostic = mock(Diagnostic.class);
        var diagnostics = new ArrayList<>(List.of(diagnostic));

        var result = new StartGameResult(
                UUID.randomUUID(), outputs, intents, "entrance", inventory, false, diagnostics);

        outputs.clear();
        intents.clear();
        inventory.put("GoldCoin", 99);
        diagnostics.clear();

        assertEquals(List.of("Output"), result.outputs());
        assertEquals(List.of(intent), result.availableIntents());
        assertEquals(Map.of("GoldCoin", 3), result.inventory());
        assertEquals(List.of(diagnostic), result.diagnostics());
    }

    @Test
    void executeIntentRejectsNullSessionIdBeforeStoreCall() {
        assertThrows(IllegalArgumentException.class, () -> service.executeIntent(null, "train"));

        verifyNoInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void executeIntentRejectsBlankIntentBeforeStoreCall() {
        var id = UUID.randomUUID();

        for (String name : new String[] {null, "", " \t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> service.executeIntent(id, name));
        }

        verifyNoInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void executeIntentMapsUnknownSessionToApplicationError() {
        var id = UUID.randomUUID();
        var store = new GameSessionStore();
        var turnService = new GameService(validationService, gameEngine, store);

        var error = assertThrows(
                GameApplicationException.class, () -> turnService.executeIntent(id, "train"));

        assertEquals(GameErrorCode.SESSION_NOT_FOUND, error.errorCode());
        assertTrue(error.diagnostics().isEmpty());
        assertTrue(store.findById(id).isEmpty());
        verifyNoInteractions(validationService, gameEngine);
    }

    @Test
    void executeIntentRejectsFinishedSessionBeforeEngineCall() {
        var fixture = new TurnFixture();
        var definition = new DslParserFacade().parse("""
            world {
                scenes {
                    scene ending { description: "The end" end scene }
                }
            }
            """);
        var session = new GameSession(
                UUID.randomUUID(), definition, new GameStateFactory().create(definition));
        fixture.store.create(session);
        var turnService = new GameService(validationService, gameEngine, fixture.store);

        var error = assertThrows(
                GameApplicationException.class,
                () -> turnService.executeIntent(session.id(), "train"));

        assertEquals(GameErrorCode.SESSION_FINISHED, error.errorCode());
        assertSame(session, fixture.store.findById(session.id()).orElseThrow());
        verifyNoInteractions(validationService, gameEngine);
    }

    @Test
    void executeIntentUpdatesInsideStoreAtomicFunction() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();
        var expected = fixture.engine.executeIntent(session.definition(), session.state(), "train");

        when(sessionStore.update(
                org.mockito.ArgumentMatchers.eq(session.id()),
                org.mockito.ArgumentMatchers.<Function<GameSession, GameSession>>any()))
                .thenAnswer(invocation -> {
                    verifyNoInteractions(gameEngine);
                    Function<GameSession, GameSession> updater = invocation.getArgument(1);
                    return updater.apply(session);
                });

        when(gameEngine.executeIntent(
                same(session.definition()), same(session.state()), org.mockito.ArgumentMatchers.eq("train")))
                .thenReturn(expected);

        var turn = service.executeIntent(session.id(), "train");

        assertEquals(List.of("Trained."), turn.outputs());
        verify(sessionStore).update(
                org.mockito.ArgumentMatchers.eq(session.id()),
                org.mockito.ArgumentMatchers.<Function<GameSession, GameSession>>any());
        verify(sessionStore, never()).findById(any(UUID.class));
        verify(gameEngine).executeIntent(
                same(session.definition()), same(session.state()), org.mockito.ArgumentMatchers.eq("train"));
        verifyNoMoreInteractions(sessionStore, gameEngine);
        verifyNoInteractions(validationService);
    }

    @Test
    void executeIntentPersistsNewImmutableStateWithSameIdentity() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();

        var result = fixture.service.executeIntent(session.id(), "train");
        var committed = fixture.store.findById(session.id()).orElseThrow();

        assertEquals(session.id(), committed.id());
        assertSame(session.definition(), committed.definition());
        assertEquals(7, session.state().variables().get("hp"));
        assertEquals(9, committed.state().variables().get("hp"));
        assertThrows(UnsupportedOperationException.class,
                () -> committed.state().variables().put("hp", 99));

        assertEquals(List.of("Trained."), result.outputs());
        assertEquals(List.of(new AvailableIntentResult("train", "Train")), result.availableIntents());
        assertEquals("entrance", result.currentSceneName());
        assertEquals(Map.of(), result.inventory());
        assertFalse(result.finished());
        assertThrows(UnsupportedOperationException.class, () -> result.outputs().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.availableIntents().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.inventory().put("Coin", 1));
    }

    @Test
    void twoDeterministicTurnsAdvanceTheSameSession() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();

        fixture.service.executeIntent(session.id(), "train");
        var first = fixture.store.findById(session.id()).orElseThrow();

        fixture.service.executeIntent(session.id(), "train");
        var second = fixture.store.findById(session.id()).orElseThrow();

        assertEquals(7, session.state().variables().get("hp"));
        assertEquals(9, first.state().variables().get("hp"));
        assertEquals(11, second.state().variables().get("hp"));
    }

    @Test
    void turnInFirstSessionDoesNotChangeSecondSession() {
        var fixture = new TurnFixture();
        var first = fixture.newSession();
        var second = fixture.newSession();

        fixture.service.executeIntent(first.id(), "train");
        assertSame(second, fixture.store.findById(second.id()).orElseThrow());

        fixture.service.executeIntent(second.id(), "train");
        var updatedSecond = fixture.store.findById(second.id()).orElseThrow();

        fixture.service.executeIntent(first.id(), "train");

        assertEquals(11, fixture.store.findById(first.id()).orElseThrow().state().variables().get("hp"));
        assertSame(updatedSecond, fixture.store.findById(second.id()).orElseThrow());
        assertEquals(9, updatedSecond.state().variables().get("hp"));
    }

    @Test
    void unknownCurrentSceneIntentDoesNotReplaceSession() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();

        var error = assertThrows(
                GameApplicationException.class,
                () -> fixture.service.executeIntent(session.id(), "Train"));

        assertEquals(GameErrorCode.UNKNOWN_INTENT, error.errorCode());
        assertSame(session, fixture.store.findById(session.id()).orElseThrow());
    }

    @Test
    void engineFailureDoesNotReplaceExistingSession() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();
        var turnService = new GameService(validationService, gameEngine, fixture.store);

        for (var failure : List.of(
                new IllegalStateException("Invalid engine state"),
                new IllegalArgumentException("Invalid action operand"),
                new NoSuchElementException("Missing engine value"))) {

            doThrow(failure).when(gameEngine).executeIntent(session.definition(), session.state(), "train");

            var thrown = assertThrows(
                    RuntimeException.class, () -> turnService.executeIntent(session.id(), "train"));

            assertSame(failure, thrown);
            assertSame(session, fixture.store.findById(session.id()).orElseThrow());
        }
    }

    private void stubSuccessfulStart(List<Diagnostic> diagnostics) {
        var outcome = ValidationOutcome.valid(diagnostics, fixture.definition, "compiled context");
        assertFalse(outcome.hasErrors(), "Successful fixture must not contain errors");
        when(validationService.validate(SOURCE)).thenReturn(outcome);
        when(gameEngine.start(same(fixture.definition))).thenReturn(fixture.result);
    }

    private static final class varFixture {
        private final hu.bodiadam.rpg.dsl.model.GameDefinition definition =
                new DslParserFacade().parse(SOURCE);

        private final GameState state = createState();

        private final EngineResult result = new EngineResult(
                state,
                List.of("First output", "Second output"),
                List.of(
                        new IntentDefinition("look", "Look around"),
                        new IntentDefinition("wait_here", "Wait here")),
                false);

        private GameState createState() {
            var base = new GameStateFactory().create(definition);

            return new GameState(
                    base.currentSceneName(),
                    base.variables(),
                    Map.of("GoldCoin", 3),
                    base.itemStates(),
                    base.actorStates(),
                    base.finished());
        }
    }

    private final class TurnFixture {
        private final GameSessionStore store = new GameSessionStore();
        private final GameEngine engine;
        private final GameService service;

        private TurnFixture() {
            var random = new Random(0);
            var expressions = new ExpressionEvaluator();
            var conditions = new ConditionEvaluator(expressions);
            var actions = new ActionExecutor(expressions, conditions, random);

            engine = new GameEngine(new GameStateFactory(), actions, conditions, random);
            service = new GameService(validationService, engine, store);
        }

        private GameSession newSession() {
            var definition = new DslParserFacade().parse("""
                vars { hp: 7 }
                world {
                    scenes {
                        scene entrance {
                            description: "Entrance"
                            intents {
                                intent train { description: "Train" }
                            }
                            on train chance 100 {
                                success {
                                    add 2 to hp
                                    narrate "Trained."
                                }
                                fail {}
                            }
                        }
                    }
                }
                """);

            var initial = engine.start(definition);
            var session = new GameSession(UUID.randomUUID(), definition, initial.state());
            store.create(session);
            return session;
        }
    }
    
}