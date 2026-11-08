package hu.bodiadam.rpg.api.mapper;

import hu.bodiadam.rpg.application.AvailableIntentResult;
import hu.bodiadam.rpg.application.StartGameResult;
import hu.bodiadam.rpg.application.TurnResult;
import hu.bodiadam.rpg.dsl.validation.DiagnosticSeverity;
import hu.bodiadam.rpg.generated.model.*;
import hu.bodiadam.rpg.dsl.validation.Diagnostic;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import java.util.List;
import java.util.Map;

@Mapper(componentModel = "spring")
public interface GameResponseMapper {

    @Mapping(target = "inventory", source = "inventory", qualifiedByName = "inventoryEntries")
    StartResponseDto startGameResultToStartResponseDto(StartGameResult result);

    @Mapping(target = "inventory", source = "inventory", qualifiedByName = "inventoryEntries")
    TurnResponseDto turnResultToTurnResponseDto(TurnResult result);

    AvailableIntentDto availableIntentResultToAvailableIntentDto(AvailableIntentResult intent);

    DiagnosticDto diagnosticToDiagnosticDto(Diagnostic diagnostic);

    default DiagnosticDto.SeverityEnum diagnosticSeverityToDiagnosticDtoSeverity(DiagnosticSeverity severity) {
        return DiagnosticDto.SeverityEnum.fromValue(severity.name());
    }

    @Named("inventoryEntries")
    default List<InventoryEntryDto> inventoryEntriesToInventoryEntryDtos(Map<String, Integer> inventory) {
        return inventory.entrySet().stream()
                .map(entry -> inventoryEntryToInventoryEntryDto(entry.getKey(), entry.getValue()))
                .toList();
    }

    @Mapping(target = "itemName", source = "itemName")
    @Mapping(target = "quantity", source = "quantity")
    InventoryEntryDto inventoryEntryToInventoryEntryDto(String itemName, Integer quantity);
}
