package hu.bodiadam.rpg.api;

import hu.bodiadam.rpg.api.mapper.GameResponseMapper;
import hu.bodiadam.rpg.application.GameService;
import hu.bodiadam.rpg.generated.api.GameApi;
import hu.bodiadam.rpg.generated.model.*;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
public class GameApiController implements GameApi {

    private final GameService gameService;
    private final GameResponseMapper gameResponseMapper;

    @Override
    public ResponseEntity<StartResponseDto> startGame(StartRequestDto startRequestDto) {
        if (startRequestDto == null) throw new IllegalArgumentException("StartRequest must not be null");

        String source = startRequestDto.getSource();
        if (source == null || source.isBlank()) throw new IllegalArgumentException("source must not be null or blank");

        var result = gameService.start(source);
        var response = gameResponseMapper.startGameResultToStartResponseDto(result);
        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<TurnResponseDto> submitTurn(UUID sessionId, TurnRequestDto request) {
        if (sessionId == null) throw new IllegalArgumentException("sessionId must not be null");
        if (request == null) throw new IllegalArgumentException("Turn request must not be null");

        String message = request.getMessage();
        if (message == null || message.isBlank()) throw new IllegalArgumentException("message must not be null or blank");
        var result = gameService.submitTurn(sessionId, message);

        var response = gameResponseMapper.turnResultToTurnResponseDto(result);
        return ResponseEntity.ok(response);
    }
}
