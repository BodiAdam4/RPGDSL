package hu.bodiadam.rpg.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import hu.bodiadam.rpg.api.mapper.GameResponseMapper;
import hu.bodiadam.rpg.application.AvailableIntentResult;
import hu.bodiadam.rpg.application.GameService;
import hu.bodiadam.rpg.application.StartGameResult;
import hu.bodiadam.rpg.application.TurnResult;
import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import hu.bodiadam.rpg.dsl.validation.DiagnosticSeverity;
import hu.bodiadam.rpg.generated.model.DiagnosticDto;
import hu.bodiadam.rpg.generated.model.StartRequestDto;
import hu.bodiadam.rpg.generated.model.TurnRequestDto;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;

class GameApiControllerTest {

    private static final String SOURCE = "world { scenes {} }";
    private static final UUID SESSION_ID = UUID.randomUUID();

    private final GameService gameService = mock(GameService.class);

    private final GameApiController controller = new GameApiController(
            gameService, Mappers.getMapper(GameResponseMapper.class));

    @Test
    void mapsStartApplicationResultToSessionStartResponse() {
        var inventory = new LinkedHashMap<String, Integer>();
        inventory.put("GoldCoin", 6);
        inventory.put("MoonRelic", 1);

        var result = new StartGameResult(
                SESSION_ID,
                List.of("The gate opens.", "You enter."),
                List.of(new AvailableIntentResult("look", "Look around")),
                "entrance",
                inventory,
                false,
                List.of());

        when(gameService.start(SOURCE)).thenReturn(result);

        var response = controller.startGame(startRequest(SOURCE));

        assertEquals(200, response.getStatusCode().value());
        var body = response.getBody();
        assertNotNull(body);

        assertEquals(SESSION_ID, body.getSessionId());
        assertEquals(result.outputs(), body.getOutputs());
        assertNotSame(result.outputs(), body.getOutputs());
        assertEquals("entrance", body.getCurrentSceneName());
        assertEquals(Boolean.FALSE, body.getFinished());

        assertEquals(2, body.getInventory().size());
        assertEquals("GoldCoin", body.getInventory().get(0).getItemName());
        assertEquals(6, body.getInventory().get(0).getQuantity());
        assertEquals("MoonRelic", body.getInventory().get(1).getItemName());
        assertEquals(1, body.getInventory().get(1).getQuantity());

        verify(gameService).start(SOURCE);
        verifyNoMoreInteractions(gameService);
    }

    @Test
    void mapsStartDiagnosticsWithoutDroppingCode() {
        var diagnostic = new Diagnostic(
                3, 7, DiagnosticSeverity.WARN, "TEST_WARNING", "Check this scene");

        when(gameService.start(SOURCE))
                .thenReturn(startResult(List.of(), List.of(diagnostic)));

        var body = controller.startGame(startRequest(SOURCE)).getBody();
        assertNotNull(body);
    }

    @Test
    void rejectsBlankStartSourceBeforeServiceCall() {
        assertThrows(IllegalArgumentException.class, () -> controller.startGame(null));

        for (String source : new String[] {null, "", " \t\n"}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> controller.startGame(startRequest(source)));
        }

        verifyNoInteractions(gameService);
    }

    @Test
    void callsSubmitTurnWithPathUuidAndMessageOnly() {
        String message = "train";

        when(gameService.submitTurn(SESSION_ID, message))
                .thenReturn(new TurnResult(
                        TurnResult.Status.EXECUTED, List.of(), List.of(), "entrance", Map.of(), false));
        controller.submitTurn(SESSION_ID, turnRequest(message));

        var sessionIdCaptor = ArgumentCaptor.forClass(UUID.class);
        var messageCaptor = ArgumentCaptor.forClass(String.class);

        verify(gameService).submitTurn(sessionIdCaptor.capture(), messageCaptor.capture());
        assertEquals(SESSION_ID, sessionIdCaptor.getValue());
        assertEquals(message, messageCaptor.getValue());
        verifyNoMoreInteractions(gameService);
    }

    @Test
    void mapsTurnApplicationResultWithoutSessionIdOrDiagnostics() throws Exception {
        var result = new TurnResult(TurnResult.Status.EXECUTED,
                List.of("You leave.", "The game ends."),
                List.of(),
                "ending_departure",
                Map.of("GoldCoin", 2),
                true);

        when(gameService.submitTurn(SESSION_ID, "leave")).thenReturn(result);

        var response = controller.submitTurn(SESSION_ID, turnRequest("leave"));

        assertEquals(200, response.getStatusCode().value());
        var body = response.getBody();
        assertNotNull(body);

        assertEquals(result.outputs(), body.getOutputs());
        assertNotSame(result.outputs(), body.getOutputs());
        assertEquals(List.of(), body.getAvailableIntents());
        assertEquals("ending_departure", body.getCurrentSceneName());
        assertEquals(Boolean.TRUE, body.getFinished());

        assertEquals(1, body.getInventory().size());
        assertEquals("GoldCoin", body.getInventory().get(0).getItemName());
        assertEquals(2, body.getInventory().get(0).getQuantity());

        assertEquals(
                Set.of("outputs", "availableIntents", "currentSceneName", "inventory", "finished"),
                readableProperties(body));
    }

    @Test
    void mapsAvailableIntentNameAndDescriptionInOrder() {
        when(gameService.start(SOURCE)).thenReturn(startResult(
                List.of(
                        new AvailableIntentResult("wait_here", "Wait here"),
                        new AvailableIntentResult("look", "Look around")),
                List.of()));

        var body = controller.startGame(startRequest(SOURCE)).getBody();
        assertNotNull(body);

        var intents = body.getAvailableIntents();
        assertEquals(2, intents.size());

        assertEquals("wait_here", intents.get(0).getName());
        assertEquals("Wait here", intents.get(0).getDescription());
        assertEquals("look", intents.get(1).getName());
        assertEquals("Look around", intents.get(1).getDescription());
    }

    @Test
    void doesNotExposeVariablesPropertiesSourcePromptOrProviderData() throws Exception {
        when(gameService.start(SOURCE)).thenReturn(startResult(
                List.of(new AvailableIntentResult("look", "Look around")),
                List.of()));

        var body = controller.startGame(startRequest(SOURCE)).getBody();
        assertNotNull(body);

        assertEquals(
                Set.of(
                        "sessionId", "outputs", "availableIntents", "currentSceneName",
                        "inventory", "finished"),
                readableProperties(body));
        assertEquals(
                Set.of("name", "description"),
                readableProperties(body.getAvailableIntents().get(0)));
        assertEquals(
                Set.of("itemName", "quantity"),
                readableProperties(body.getInventory().get(0)));
    }

    @Test
    void rejectsBlankTurnMessageBeforeServiceCall() {
        assertThrows(
                IllegalArgumentException.class,
                () -> controller.submitTurn(null, turnRequest("train")));
        assertThrows(
                IllegalArgumentException.class,
                () -> controller.submitTurn(SESSION_ID, null));

        for (String message : new String[] {null, "", " \t\n"}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> controller.submitTurn(SESSION_ID, turnRequest(message)));
        }

        verifyNoInteractions(gameService);
    }

    private static StartGameResult startResult(
            List<AvailableIntentResult> intents, List<Diagnostic> diagnostics) {
        return new StartGameResult(
                SESSION_ID,
                List.of("Started."),
                intents,
                "entrance",
                Map.of("GoldCoin", 1),
                false,
                diagnostics);
    }

    private static StartRequestDto startRequest(String source) {
        var request = new StartRequestDto();
        request.setSource(source);
        return request;
    }

    private static TurnRequestDto turnRequest(String message) {
        var request = new TurnRequestDto();
        request.setMessage(message);
        return request;
    }

    private static Set<String> readableProperties(Object dto) throws Exception {
        return Arrays.stream(
                        Introspector.getBeanInfo(dto.getClass(), Object.class)
                                .getPropertyDescriptors())
                .filter(property -> property.getReadMethod() != null)
                .map(PropertyDescriptor::getName)
                .collect(Collectors.toSet());
    }
}