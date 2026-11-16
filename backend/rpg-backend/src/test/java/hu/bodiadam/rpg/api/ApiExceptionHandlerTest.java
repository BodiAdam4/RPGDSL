package hu.bodiadam.rpg.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import hu.bodiadam.rpg.api.mapper.GameResponseMapper;
import hu.bodiadam.rpg.application.GameApplicationException;
import hu.bodiadam.rpg.application.GameErrorCode;
import hu.bodiadam.rpg.application.GameService;
import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import hu.bodiadam.rpg.dsl.validation.DiagnosticSeverity;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ApiExceptionHandlerTest {

    private static final UUID SESSION_ID = UUID.randomUUID();
    private static final String SOURCE = "world { scenes {} }";
    private static final String MESSAGE = "look";

    private final GameService gameService = mock(GameService.class);
    private final GameResponseMapper mapper = Mappers.getMapper(GameResponseMapper.class);

    private final org.springframework.test.web.servlet.MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new GameApiController(gameService, mapper))
                    .setControllerAdvice(new ApiExceptionHandler(mapper))
                    .build();

    @Test
    void mapsBadRequestAndMalformedUuidTo400() throws Exception {
        assertError(start("{\"source\":\"   \"}"), 400, "BAD_REQUEST");
        assertError(start("{"), 400, "BAD_REQUEST");

        assertError(
                mvc.perform(post("/api/start").contentType(MediaType.APPLICATION_JSON)),
                400, "BAD_REQUEST");

        assertError(
                mvc.perform(post("/api/turn/{sessionId}", "not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"look\"}")),
                400, "BAD_REQUEST");

        verifyNoInteractions(gameService);
    }

    @Test
    void mapsSessionNotFoundTo404() throws Exception {
        stubTurnError(GameErrorCode.SESSION_NOT_FOUND);

        assertError(turn(), 404, "SESSION_NOT_FOUND")
                .andExpect(jsonPath("$.diagnostics").doesNotExist());

        verify(gameService).submitTurn(SESSION_ID, MESSAGE);
        verifyNoMoreInteractions(gameService);
    }

    @Test
    void mapsFinishedSessionTo409() throws Exception {
        stubTurnError(GameErrorCode.SESSION_FINISHED);

        assertError(turn(), 409, "SESSION_FINISHED")
                .andExpect(jsonPath("$.diagnostics").doesNotExist());
    }

    @Test
    void mapsInvalidDslTo422WithDiagnostics() throws Exception {
        var diagnostic = new Diagnostic(
                3, 7, DiagnosticSeverity.ERROR, "SYNTAX_ERROR", "Invalid scene declaration");

        when(gameService.start(SOURCE)).thenThrow(new GameApplicationException(
                GameErrorCode.INVALID_DSL, "Internal validation summary", List.of(diagnostic)));

        assertError(start("{\"source\":\"world { scenes {} }\"}"), 422, "INVALID_DSL")
                .andExpect(jsonPath("$.diagnostics.length()").value(1))
                .andExpect(jsonPath("$.diagnostics[0].line").value(3))
                .andExpect(jsonPath("$.diagnostics[0].character").value(7))
                .andExpect(jsonPath("$.diagnostics[0].severity").value("ERROR"))
                .andExpect(jsonPath("$.diagnostics[0].code").value("SYNTAX_ERROR"))
                .andExpect(jsonPath("$.diagnostics[0].message").value("Invalid scene declaration"));

        verify(gameService).start(SOURCE);
        verifyNoMoreInteractions(gameService);
    }

    @Test
    void mapsUnknownIntentTo422() throws Exception {
        stubTurnError(GameErrorCode.UNKNOWN_INTENT);

        assertError(turn(), 422, "UNKNOWN_INTENT")
                .andExpect(jsonPath("$.diagnostics").doesNotExist());
    }

    @Test
    void mapsUnexpectedInvariantFailureTo500WithoutInternalDetails() throws Exception {
        when(gameService.submitTurn(SESSION_ID, MESSAGE)).thenThrow(
                new IllegalStateException("secret-source secret-prompt secret-provider-response"));

        assertError(turn(), 500, "INTERNAL_ERROR")
                .andExpect(jsonPath("$.message").value("An unexpected error occurred."))
                .andExpect(jsonPath("$.diagnostics").doesNotExist())
                .andExpect(jsonPath("$.trace").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.stackTrace").doesNotHaveJsonPath())
                .andExpect(content().string(not(containsString("secret-source"))))
                .andExpect(content().string(not(containsString("secret-prompt"))))
                .andExpect(content().string(not(containsString("secret-provider-response"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));

        verify(gameService).submitTurn(SESSION_ID, MESSAGE);
        verifyNoMoreInteractions(gameService);
    }

    @Test
    void usesSameErrorBodyShapeForAllStatuses() throws Exception {
        assertShape(assertError(start("{"), 400, "BAD_REQUEST"));

        stubTurnError(GameErrorCode.SESSION_NOT_FOUND);
        assertShape(assertError(turn(), 404, "SESSION_NOT_FOUND"));

        stubTurnError(GameErrorCode.SESSION_FINISHED);
        assertShape(assertError(turn(), 409, "SESSION_FINISHED"));

        stubTurnError(GameErrorCode.UNKNOWN_INTENT);
        assertShape(assertError(turn(), 422, "UNKNOWN_INTENT"));

        org.mockito.Mockito.doThrow(new IllegalStateException("internal"))
                .when(gameService).submitTurn(SESSION_ID, MESSAGE);
        assertShape(assertError(turn(), 500, "INTERNAL_ERROR"));
    }

    private void stubTurnError(GameErrorCode code) {
        org.mockito.Mockito.doThrow(new GameApplicationException(
                        code, "Internal exception message", List.of()))
                .when(gameService).submitTurn(SESSION_ID, MESSAGE);
    }

    private ResultActions start(String body) throws Exception {
        return mvc.perform(post("/api/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions turn() throws Exception {
        return mvc.perform(post("/api/turn/{sessionId}", SESSION_ID)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"look\"}"));
    }

    private static ResultActions assertError(
            ResultActions response, int expectedStatus, String expectedCode) throws Exception {
        return response
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(expectedCode))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    private static void assertShape(ResultActions response) throws Exception {
        response.andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.sessionId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.outputs").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.trace").doesNotHaveJsonPath());
    }
}