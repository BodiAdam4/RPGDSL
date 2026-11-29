import { Injectable, signal } from '@angular/core';
import { StartResponseDto, TurnResponseDto } from '../api.types';

interface PlaySessionState {
  sessionId: string;
  snapshot: TurnResponseDto | null;
}

@Injectable({ providedIn: 'root' })
export class PlaySessionService {
  private readonly currentState = signal<PlaySessionState | null>(null);

  readonly state = this.currentState.asReadonly();

  acceptStart(response: StartResponseDto): boolean {
    if (
      typeof response?.sessionId !== 'string' ||
      response.sessionId.trim() === '' ||
      !this.isValidSnapshot(response)
    ) {
      return false;
    }

    this.currentState.set({
      sessionId: response.sessionId,
      snapshot: response,
    });
    return true;
  }

  openSession(sessionId: string): void {
    if (this.currentState()?.sessionId === sessionId) {
      return;
    }

    this.currentState.set({ sessionId, snapshot: null });
  }

  private isValidSnapshot(response: TurnResponseDto): boolean {
    return (
      !!response &&
      typeof response.currentSceneName === 'string' &&
      typeof response.finished === 'boolean' &&
      Array.isArray(response.outputs) &&
      response.outputs.every((output) => typeof output === 'string') &&
      Array.isArray(response.inventory) &&
      response.inventory.every((entry) =>
        typeof entry?.itemName === 'string' &&
        Number.isInteger(entry.quantity) &&
        entry.quantity > 0
      ) &&
      Array.isArray(response.availableIntents) &&
      response.availableIntents.every((intent) =>
        typeof intent?.name === 'string' &&
        typeof intent.description === 'string'
      )
    );
  }
}