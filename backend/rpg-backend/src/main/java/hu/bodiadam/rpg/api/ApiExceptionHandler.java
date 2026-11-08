package hu.bodiadam.rpg.api;

import hu.bodiadam.rpg.api.mapper.GameResponseMapper;
import hu.bodiadam.rpg.application.GameApplicationException;
import hu.bodiadam.rpg.application.GameErrorCode;
import hu.bodiadam.rpg.generated.model.ApiErrorDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = GameApiController.class)
@RequiredArgsConstructor
public class ApiExceptionHandler {

    private final GameResponseMapper responseMapper;

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorDto> handleBadRequest(IllegalArgumentException exception) {
        return badRequest();
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ApiErrorDto> handleBindingFailure(Exception exception) {
        return badRequest();
    }

    @ExceptionHandler(GameApplicationException.class)
    public ResponseEntity<ApiErrorDto> handleGameError(GameApplicationException exception) {
        var code = exception.errorCode();

        var status = switch (code) {
            case SESSION_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case SESSION_FINISHED -> HttpStatus.CONFLICT;
            case INVALID_DSL, UNKNOWN_INTENT -> HttpStatus.UNPROCESSABLE_ENTITY;
        };

        var message = switch (code) {
            case SESSION_NOT_FOUND -> "Game session not found.";
            case SESSION_FINISHED -> "The game session is already finished.";
            case INVALID_DSL -> "The DSL contains validation errors.";
            case UNKNOWN_INTENT -> "No available intent matches the message in the current scene.";
        };

        var body = errorBody(code.name(), message);

        if (code == GameErrorCode.INVALID_DSL) {
            body.setDiagnostics(exception.diagnostics().stream()
                    .map(responseMapper::diagnosticToDiagnosticDto)
                    .toList());
        }

        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorDto> handleUnexpectedFailure(Exception exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(errorBody("INTERNAL_ERROR", "An unexpected error occurred."));
    }

    private static ResponseEntity<ApiErrorDto> badRequest() {
        return ResponseEntity.badRequest()
                .body(errorBody("BAD_REQUEST", "The request is invalid."));
    }

    private static ApiErrorDto errorBody(String code, String message) {
        var body = new ApiErrorDto();
        body.setCode(code);
        body.setMessage(message);
        body.setDiagnostics(null);
        return body;
    }
}