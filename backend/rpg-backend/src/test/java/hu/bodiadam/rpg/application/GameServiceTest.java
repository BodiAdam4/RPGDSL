package hu.bodiadam.rpg.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

import hu.bodiadam.rpg.api.DslValidationService;
import hu.bodiadam.rpg.api.ValidationOutcome;
import hu.bodiadam.rpg.application.intent.IntentClassification;
import hu.bodiadam.rpg.application.intent.IntentClassificationRequest;
import hu.bodiadam.rpg.application.intent.IntentClassifier;
import hu.bodiadam.rpg.application.intent.IntentClassifierException;
import hu.bodiadam.rpg.application.intent.IntentClassifierFailure;
import hu.bodiadam.rpg.application.intent.IntentOption;
import hu.bodiadam.rpg.application.intent.IntentSelectionService;
import hu.bodiadam.rpg.dsl.model.intent.IntentDefinition;
import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import hu.bodiadam.rpg.dsl.validation.DiagnosticSeverity;
import hu.bodiadam.rpg.engine.ActionExecutor;
import hu.bodiadam.rpg.engine.ConditionEvaluator;
import hu.bodiadam.rpg.engine.EngineResult;
import hu.bodiadam.rpg.engine.ExpressionEvaluator;
import hu.bodiadam.rpg.engine.GameEngine;
import hu.bodiadam.rpg.runtime.GameSession;
import hu.bodiadam.rpg.runtime.GameSessionStore;
import hu.bodiadam.rpg.runtime.GameState;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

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

    private static final String EXACT_TURN_SOURCE = """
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
            """;

    private static final String CLASSIFICATION_SOURCE = """
            items {
                stackable item GoldCoin { description: "A gold coin" }
            }
            start {
                give 2 GoldCoin
            }
            world {
                scenes {
                    scene entrance {
                        description: "Entrance"
                        intents {
                            intent train { description: "Train at the gate" }
                            intent go_hall { description: "Go to the hall" }
                        }
                        on train chance 100 {
                            success {
                                consume 1 GoldCoin
                                narrate "You train."
                            }
                            fail {}
                        }
                        on go_hall chance 100 {
                            success {
                                consume 1 GoldCoin
                                go to hall
                            }
                            fail {}
                        }
                    }
                    scene hall {
                        description: "Hall"
                        intents {
                            intent wait_here { description: "Wait in the hall" }
                        }
                        on wait_here chance 100 { success {} fail {} }
                    }
                }
            }
            """;

    private static final String FINISHED_SOURCE = """
            world {
                scenes {
                    scene ending { description: "The end" end scene }
                }
            }
            """;

    private static final String CLARIFICATION_OUTPUT = "Sajnos ezt nem értettem. Kérlek, nézd meg a „Mit tehetek?” gombbal a rendelkezésre álló lehetőségeket, majd fogalmazd meg újra, mit szeretnél tenni!";

    private static final List<IntentOption> ENTRANCE_OPTIONS = List.of(
            new IntentOption("train", "Train at the gate"),
            new IntentOption("go_hall", "Go to the hall"));

    private static final List<AvailableIntentResult> ENTRANCE_INTENTS = List.of(
            new AvailableIntentResult("train", "Train at the gate"),
            new AvailableIntentResult("go_hall", "Go to the hall"));

    private static final List<AvailableIntentResult> HALL_INTENTS = List.of(
            new AvailableIntentResult("wait_here", "Wait in the hall"));

    private final DslValidationService validationService = mock(DslValidationService.class);
    private final GameEngine gameEngine = mock(GameEngine.class);
    private final GameSessionStore sessionStore = mock(GameSessionStore.class);
    private final IntentSelectionService selectionService = mock(IntentSelectionService.class);
    private final GameNarrator narrator = new GameNarrator(new ObjectMapper(), null,false);
    private final GameService service = new GameService(
            validationService, gameEngine, sessionStore, selectionService, narrator);

    @Test
    void startRejectsNullOrBlankSourceBeforeValidation() {
        for (String source : new String[] {null, "", " \t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> service.start(source));
        }

        verifyNoInteractions(validationService, gameEngine, sessionStore, selectionService);
    }

    @Test
    void startRejectsInvalidDslAndDoesNotStartOrPersist() {
        var diagnostic = new Diagnostic(
                1, 1, DiagnosticSeverity.ERROR, "INVALID_SOURCE", "Invalid DSL");

        when(validationService.validate(SOURCE))
                .thenReturn(ValidationOutcome.invalid(List.of(diagnostic)));

        var error = assertThrows(GameApplicationException.class, () -> service.start(SOURCE));

        assertEquals(GameErrorCode.INVALID_DSL, error.errorCode());
        assertEquals(List.of(diagnostic), error.diagnostics());
        verify(validationService).validate(SOURCE);
        verifyNoMoreInteractions(validationService);
        verifyNoInteractions(gameEngine, sessionStore, selectionService);
    }

    @Test
    void startCallsValidationEngineAndSaveInOrder() {
        var fixture = stubSuccessfulStart(List.of());

        service.start(SOURCE);

        var order = inOrder(validationService, gameEngine, sessionStore);
        order.verify(validationService).validate(SOURCE);
        order.verify(gameEngine).start(same(fixture.session().definition()));
        order.verify(sessionStore).create(any(GameSession.class));
        verifyNoMoreInteractions(validationService, gameEngine, sessionStore);
        verifyNoInteractions(selectionService);
    }

    @Test
    void startPersistsUuidDefinitionAndEngineState() {
        var fixture = stubSuccessfulStart(List.of());

        var result = service.start(SOURCE);

        var captor = ArgumentCaptor.forClass(GameSession.class);
        verify(sessionStore).create(captor.capture());
        var saved = captor.getValue();

        assertNotNull(saved.id());
        assertEquals(saved.id(), result.sessionId());
        assertSame(fixture.session().definition(), saved.definition());
        assertSame(fixture.result().state(), saved.state());
    }

    @Test
    void startExposesOutputsAvailableIntentsVisibleStateAndDiagnostics() {
        var diagnostic = mock(Diagnostic.class);
        var diagnostics = new ArrayList<>(List.of(diagnostic));
        stubSuccessfulStart(diagnostics);

        var result = service.start(SOURCE);

        diagnostics.clear();

        assertEquals(List.of("First output", "Second output"), result.outputs());
        assertEquals(List.of(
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
                List.of("sessionId", "outputs", "availableIntents", "currentSceneName",
                        "inventory", "finished", "diagnostics"),
                Arrays.stream(result.getClass().getRecordComponents())
                        .map(RecordComponent::getName)
                        .toList());
    }

    @Test
    void startDoesNotReturnResultWhenSaveNewFails() {
        var fixture = stubSuccessfulStart(List.of());
        var failure = new IllegalStateException("Store rejected session");
        doThrow(failure).when(sessionStore).create(any(GameSession.class));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.start(SOURCE)));

        var order = inOrder(validationService, gameEngine, sessionStore);
        order.verify(validationService).validate(SOURCE);
        order.verify(gameEngine).start(same(fixture.session().definition()));
        order.verify(sessionStore).create(any(GameSession.class));
        verifyNoMoreInteractions(validationService, gameEngine, sessionStore);
    }

    @Test
    void startDoesNotPersistWhenEngineFails() {
        var fixture = stubSuccessfulStart(List.of());
        var failure = new IllegalStateException("Engine start failed");
        doThrow(failure).when(gameEngine).start(same(fixture.session().definition()));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.start(SOURCE)));

        verifyNoInteractions(sessionStore, selectionService);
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

        verifyNoInteractions(validationService, gameEngine, sessionStore, selectionService);
    }

    @Test
    void executeIntentRejectsBlankIntentBeforeStoreCall() {
        var id = UUID.randomUUID();

        for (String name : new String[] {null, "", " \t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> service.executeIntent(id, name));
        }

        verifyNoInteractions(validationService, gameEngine, sessionStore, selectionService);
    }

    @Test
    void executeIntentMapsUnknownSessionToApplicationError() {
        var id = UUID.randomUUID();
        var store = new GameSessionStore();
        var turnService = new GameService(validationService, gameEngine, store, selectionService, narrator);

        var error = assertThrows(GameApplicationException.class,
                () -> turnService.executeIntent(id, "train"));

        assertEquals(GameErrorCode.SESSION_NOT_FOUND, error.errorCode());
        assertTrue(error.diagnostics().isEmpty());
        assertTrue(store.findById(id).isEmpty());
        verifyNoInteractions(validationService, gameEngine, selectionService);
    }

    @Test
    void executeIntentRejectsFinishedSessionBeforeEngineCall() {
        var store = new GameSessionStore();
        var finished = createSession(newEngine(), store, FINISHED_SOURCE);
        var narrator = new GameNarrator(new ObjectMapper(), null, false);
        var turnService = new GameService(validationService, gameEngine, store, selectionService, narrator);

        var error = assertThrows(GameApplicationException.class,
                () -> turnService.executeIntent(finished.id(), "train"));

        assertEquals(GameErrorCode.SESSION_FINISHED, error.errorCode());
        assertSame(finished, store.findById(finished.id()).orElseThrow());
        verifyNoInteractions(validationService, gameEngine, selectionService);
    }

    @Test
    void executeIntentUpdatesInsideStoreAtomicFunction() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();
        var expected = fixture.engine.executeIntent(session.definition(), session.state(), "train");

        when(sessionStore.update(eq(session.id()), any()))
                .thenAnswer(invocation -> {
                    verifyNoInteractions(gameEngine);
                    Function<GameSession, GameSession> updater = invocation.getArgument(1);
                    return updater.apply(session);
                });

        when(gameEngine.executeIntent(same(session.definition()), same(session.state()), eq("train")))
                .thenReturn(expected);

        var turn = service.executeIntent(session.id(), "train");

        assertEquals(TurnResult.Status.EXECUTED, turn.status());
        assertEquals(List.of("Trained."), turn.outputs());
        verify(sessionStore).update(eq(session.id()), any());
        verify(gameEngine).executeIntent(same(session.definition()), same(session.state()), eq("train"));
        verifyNoMoreInteractions(sessionStore, gameEngine);
        verifyNoInteractions(validationService, selectionService);
    }

    @Test
    void executeIntentPersistsNewImmutableStateWithSameIdentity() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();

        var result = fixture.service.executeIntent(session.id(), "train");
        var committed = fixture.store.findById(session.id()).orElseThrow();

        assertNotSame(session, committed);
        assertEquals(session.id(), committed.id());
        assertSame(session.definition(), committed.definition());
        assertEquals(7, session.state().variables().get("hp"));
        assertEquals(9, committed.state().variables().get("hp"));
        assertThrows(UnsupportedOperationException.class,
                () -> committed.state().variables().put("hp", 99));

        assertEquals(TurnResult.Status.EXECUTED, result.status());
        assertEquals(List.of("Trained."), result.outputs());
        assertEquals(List.of(new AvailableIntentResult("train", "Train")), result.availableIntents());
        assertEquals("entrance", result.currentSceneName());
        assertEquals(Map.of(), result.inventory());
        assertFalse(result.finished());
        assertThrows(UnsupportedOperationException.class, () -> result.outputs().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.availableIntents().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.inventory().put("Coin", 1));
        verifyNoInteractions(selectionService);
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

        var error = assertThrows(GameApplicationException.class,
                () -> fixture.service.executeIntent(session.id(), "Train"));

        assertEquals(GameErrorCode.UNKNOWN_INTENT, error.errorCode());
        assertSame(session, fixture.store.findById(session.id()).orElseThrow());
    }

    @Test
    void engineFailureDoesNotReplaceExistingSession() {
        var fixture = new TurnFixture();
        var session = fixture.newSession();
        var turnService = new GameService(
                validationService, gameEngine, fixture.store, selectionService, narrator);

        for (var failure : List.of(
                new IllegalStateException("Invalid engine state"),
                new IllegalArgumentException("Invalid action operand"),
                new NoSuchElementException("Missing engine value"))) {

            doThrow(failure).when(gameEngine)
                    .executeIntent(session.definition(), session.state(), "train");

            var thrown = assertThrows(RuntimeException.class,
                    () -> turnService.executeIntent(session.id(), "train"));

            assertSame(failure, thrown);
            assertSame(session, fixture.store.findById(session.id()).orElseThrow());
        }
    }

    @Test
    void classifiesOnlyCurrentSceneIntentsBeforeExecutingTurn() {
        var fixture = new ClassificationTurnFixture(
                request -> new IntentClassification("train", 0.90, Map.of()));
        var original = fixture.session;
        var expected = fixture.realEngine.executeIntent(
                original.definition(), original.state(), "train");

        var result = fixture.service.submitTurn(original.id(), "Edzeni szeretnék.");

        assertEquals(List.of(new IntentClassificationRequest("Edzeni szeretnék.", ENTRANCE_OPTIONS)),
                fixture.requests);

        var committed = fixture.store.findById(original.id()).orElseThrow();
        assertNotSame(original, committed);
        assertEquals(original.id(), committed.id());
        assertSame(original.definition(), committed.definition());
        assertEquals(expected.state(), committed.state());
        assertEquals(Map.of("GoldCoin", 2), original.state().inventory());
        assertEquals("entrance", original.state().currentSceneName());
        assertEquals(Map.of("GoldCoin", 1), committed.state().inventory());

        assertEquals(TurnResult.Status.EXECUTED, result.status());
        assertEquals(expected.outputs(), result.outputs());
        assertEquals(expected.state().currentSceneName(), result.currentSceneName());
        assertEquals(expected.state().inventory(), result.inventory());
        assertEquals(expected.finished(), result.finished());
        assertEquals(expected.availableIntents().stream()
                        .map(intent -> new AvailableIntentResult(intent.name(), intent.description()))
                        .toList(),
                result.availableIntents());

        verify(fixture.engine).executeIntent(
                same(original.definition()), same(original.state()), eq("train"));
        verify(fixture.store).update(eq(original.id()), any());
    }

    @Test
    void doesNotCallClassifierForUnknownSession() {
        var fixture = new ClassificationTurnFixture(
                request -> fail("Classifier must not run for an unknown session"));

        var error = assertThrows(GameApplicationException.class,
                () -> fixture.service.submitTurn(UUID.randomUUID(), "Edzeni szeretnék."));

        assertEquals(GameErrorCode.SESSION_NOT_FOUND, error.errorCode());
        assertTrue(fixture.requests.isEmpty());
        verifyNoInteractions(fixture.engine);
        verify(fixture.store, never()).update(any(), any());
    }

    @Test
    void doesNotCallClassifierForFinishedSession() {
        var fixture = new ClassificationTurnFixture(
                request -> fail("Classifier must not run for a finished session"));
        var finished = createSession(fixture.realEngine, fixture.store, FINISHED_SOURCE);

        var error = assertThrows(GameApplicationException.class,
                () -> fixture.service.submitTurn(finished.id(), "Menjünk tovább."));

        assertEquals(GameErrorCode.SESSION_FINISHED, error.errorCode());
        assertTrue(fixture.requests.isEmpty());
        assertSame(finished, fixture.store.findById(finished.id()).orElseThrow());
        verifyNoInteractions(fixture.engine);
        verify(fixture.store, never()).update(any(), any());
    }

    @Test
    void returnsClarificationWithoutUpdatingStateForNoMatch() {
        assertUnchangedClarification(new ClassificationTurnFixture(
                request -> noMatch()));
    }

    @Test
    void returnsClarificationWithoutUpdatingStateForLowConfidence() {
        assertUnchangedClarification(new ClassificationTurnFixture(
                request -> new IntentClassification("train", 0.40, Map.of())));
    }

    @Test
    void returnsClarificationWithoutUpdatingStateForProviderFailure() {
        assertUnchangedClarification(new ClassificationTurnFixture(request -> {
            throw new IntentClassifierException(
                    IntentClassifierFailure.UNAVAILABLE, "Provider unavailable");
        }));
    }

    @Test
    void clarificationUsesLatestStateWhenAnotherTurnCommitsDuringClassification() {
        var duringClassification = new AtomicReference<Runnable>();
        var fixture = new ClassificationTurnFixture(request -> {
            duringClassification.get().run();
            return noMatch();
        });
        var original = fixture.session;
        var competingCommit = new AtomicReference<GameSession>();

        duringClassification.set(() -> {
            fixture.service.executeIntent(original.id(), "go_hall");
            competingCommit.set(fixture.store.findById(original.id()).orElseThrow());
        });

        var result = fixture.service.submitTurn(original.id(), "Valami mást szeretnék.");

        assertEquals(TurnResult.Status.CLARIFICATION, result.status());
        assertEquals(List.of(CLARIFICATION_OUTPUT), result.outputs());
        assertEquals(List.of(new IntentClassificationRequest(
                "Valami mást szeretnék.", ENTRANCE_OPTIONS)), fixture.requests);
        assertHallSnapshot(result);

        assertNotNull(competingCommit.get());
        assertSame(competingCommit.get(), fixture.store.findById(original.id()).orElseThrow());
        assertEquals("entrance", original.state().currentSceneName());
        assertEquals(Map.of("GoldCoin", 2), original.state().inventory());

        verify(fixture.store).update(eq(original.id()), any());
        verify(fixture.engine).executeIntent(
                same(original.definition()), same(original.state()), eq("go_hall"));
        verifyNoMoreInteractions(fixture.engine);
    }

    @Test
    void doesNotForwardPlayerMessageDirectlyToEngine() {
        var fixture = new ClassificationTurnFixture(
                request -> new IntentClassification("train", 0.90, Map.of()));
        var original = fixture.session;
        String message = "Gyakorolnék egy kicsit az őrrel.";

        fixture.service.submitTurn(original.id(), message);

        assertEquals(message, fixture.requests.getFirst().message());
        verify(fixture.engine).executeIntent(
                same(original.definition()), same(original.state()), eq("train"));
        verifyNoMoreInteractions(fixture.engine);
    }

    @Test
    void returnsStaleContextWhenAnotherTurnChangesSceneDuringClassification() {
        String message = "Edzeni szeretnék.";
        var duringClassification = new AtomicReference<Runnable>();
        var fixture = new ClassificationTurnFixture(request -> {
            if (message.equals(request.message())) {
                duringClassification.get().run();
                return new IntentClassification("train", 0.99, Map.of());
            }

            return new IntentClassification("wait_here", 0.99, Map.of());
        });

        var original = fixture.session;
        var competingCommit = new AtomicReference<GameSession>();
        var worker = Executors.newSingleThreadExecutor();

        try {
            duringClassification.set(() -> {
                var future = worker.submit(() -> {
                    fixture.service.executeIntent(original.id(), "go_hall");
                    return fixture.store.findById(original.id()).orElseThrow();
                });

                try {
                    competingCommit.set(future.get(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Test interrupted", exception);
                } catch (ExecutionException | TimeoutException exception) {
                    throw new AssertionError(
                            "Competing turn must commit before the classifier returns", exception);
                }
            });

            var stale = fixture.service.submitTurn(original.id(), message);

            assertEquals(TurnResult.Status.STALE_CONTEXT, stale.status());
            assertEquals(List.of(CLARIFICATION_OUTPUT), stale.outputs());
            assertHallSnapshot(stale);
            assertEquals(List.of(new IntentClassificationRequest(message, ENTRANCE_OPTIONS)),
                    fixture.requests);

            var committed = competingCommit.get();
            assertNotNull(committed);
            assertSame(committed, fixture.store.findById(original.id()).orElseThrow());
            assertEquals("entrance", original.state().currentSceneName());
            assertEquals(Map.of("GoldCoin", 2), original.state().inventory());

            verify(fixture.engine).executeIntent(
                    same(original.definition()), same(original.state()), eq("go_hall"));
            verifyNoMoreInteractions(fixture.engine);

            var retry = fixture.service.submitTurn(original.id(), "Itt várok.");

            assertEquals(TurnResult.Status.EXECUTED, retry.status());
            assertHallSnapshot(retry);
            assertEquals(2, fixture.requests.size());
            assertEquals(new IntentClassificationRequest(
                            "Itt várok.", List.of(new IntentOption("wait_here", "Wait in the hall"))),
                    fixture.requests.get(1));

            verify(fixture.engine).executeIntent(
                    same(committed.definition()), same(committed.state()), eq("wait_here"));
            verifyNoMoreInteractions(fixture.engine);
        } finally {
            worker.shutdownNow();
        }
    }

    private static void assertUnchangedClarification(ClassificationTurnFixture fixture) {
        var original = fixture.session;

        var result = fixture.service.submitTurn(original.id(), "Nem egyértelmű üzenet");

        assertEquals(TurnResult.Status.CLARIFICATION, result.status());
        assertEquals(List.of(CLARIFICATION_OUTPUT), result.outputs());
        assertEquals(1, fixture.requests.size());
        assertEquals("entrance", result.currentSceneName());
        assertEquals(Map.of("GoldCoin", 2), result.inventory());
        assertEquals(ENTRANCE_INTENTS, result.availableIntents());
        assertFalse(result.finished());
        assertSame(original, fixture.store.findById(original.id()).orElseThrow());

        verify(fixture.store, never()).update(any(), any());
        verifyNoInteractions(fixture.engine);
    }

    private static void assertHallSnapshot(TurnResult result) {
        assertEquals("hall", result.currentSceneName());
        assertEquals(Map.of("GoldCoin", 1), result.inventory());
        assertEquals(HALL_INTENTS, result.availableIntents());
        assertFalse(result.finished());
    }

    private static IntentClassification noMatch() {
        return new IntentClassification(
                IntentClassificationRequest.NO_MATCH_TOKEN, 0.99, Map.of());
    }

    private StartFixture stubSuccessfulStart(List<Diagnostic> diagnostics) {
        var definition = new DslParserFacade().parse(SOURCE);
        var base = new GameStateFactory().create(definition);
        var state = new GameState(
                base.currentSceneName(),
                base.variables(),
                Map.of("GoldCoin", 3),
                base.itemStates(),
                base.actorStates(),
                base.finished());

        var result = new EngineResult(
                state,
                List.of("First output", "Second output"),
                List.of(
                        new IntentDefinition("look", "Look around"),
                        new IntentDefinition("wait_here", "Wait here")),
                false);

        var outcome = ValidationOutcome.valid(diagnostics, definition, "compiled context");
        assertFalse(outcome.hasErrors(), "Successful fixture must not contain errors");

        when(validationService.validate(SOURCE)).thenReturn(outcome);
        when(gameEngine.start(same(definition))).thenReturn(result);

        return new StartFixture(new GameSession(UUID.randomUUID(), definition, state), result);
    }

    private static GameEngine newEngine() {
        var random = new Random(0);
        var expressions = new ExpressionEvaluator();
        var conditions = new ConditionEvaluator(expressions);
        var actions = new ActionExecutor(expressions, conditions, random);

        return new GameEngine(new GameStateFactory(), actions, conditions, random);
    }

    private static GameSession createSession(
            GameEngine engine, GameSessionStore store, String source) {
        var definition = new DslParserFacade().parse(source);
        var session = new GameSession(
                UUID.randomUUID(), definition, engine.start(definition).state());
        store.create(session);
        return session;
    }

    private record StartFixture(GameSession session, EngineResult result) {
    }

    private final class TurnFixture {

        private final GameSessionStore store = new GameSessionStore();
        private final GameEngine engine = newEngine();
        private final GameNarrator narrator = new GameNarrator(new ObjectMapper(), null, false);
        private final GameService service = new GameService(validationService, engine, store, selectionService, narrator);

        private GameSession newSession() {
            return createSession(engine, store, EXACT_TURN_SOURCE);
        }
    }

    private final class ClassificationTurnFixture {

        private final List<IntentClassificationRequest> requests = new ArrayList<>();
        private final GameSessionStore store = spy(new GameSessionStore());
        private final GameEngine realEngine = newEngine();
        private final GameEngine engine = spy(realEngine);
        private final GameService service;
        private final GameSession session;

        private ClassificationTurnFixture(IntentClassifier fake) {
            var selection = new IntentSelectionService(request -> {
                requests.add(request);
                return fake.classify(request);
            }, 0.75);

            service = new GameService(validationService, engine, store, selection, narrator);
            session = createSession(realEngine, store, CLASSIFICATION_SOURCE);
            clearInvocations(store);
        }
    }
}