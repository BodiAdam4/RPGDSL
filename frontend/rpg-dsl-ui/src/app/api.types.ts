export type Severity = 'ERROR' | 'WARN' | 'INFO';

export interface DiagnosticDto {
  line: number;
  character: number;
  severity: Severity;
  code?: string | null;
  message: string;
}

export interface ValidateRequestDto {
  source: string;
}
export interface ValidateResponseDto {
  diagnostics: DiagnosticDto[];
}

export interface StartRequestDto {
  source: string;
}

export interface StartResponseDto extends TurnResponseDto {
  sessionId: string;
}

export interface TurnRequestDto {
  message: string;
}

export interface TurnResponseDto {
  outputs: string[];
  availableIntents: AvailableIntentDto[];
  currentSceneName: string;
  inventory: InventoryEntryDto[];
  finished: boolean;
}

export interface AvailableIntentDto {
  name: string;
  description: string;
}

export interface InventoryEntryDto {
  itemName: string;
  quantity: number;
}

export interface ApiErrorDto {
  code: string;
  message: string;
  diagnostics?: DiagnosticDto[];
}