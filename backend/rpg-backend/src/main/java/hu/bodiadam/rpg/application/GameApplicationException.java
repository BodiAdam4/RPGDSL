package hu.bodiadam.rpg.application;

import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import java.util.List;
import java.util.Objects;

public class GameApplicationException extends RuntimeException {

    private final GameErrorCode errorCode;
    private final List<Diagnostic> diagnostics;

    public GameApplicationException(GameErrorCode errorCode, String message, List<Diagnostic> diagnostics) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.diagnostics = List.copyOf(diagnostics);
    }

    public GameErrorCode errorCode() {
        return errorCode;
    }

    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }
}