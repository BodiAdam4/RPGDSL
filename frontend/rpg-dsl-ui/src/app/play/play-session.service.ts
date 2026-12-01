import { Injectable, signal } from '@angular/core';
import { StartResponseDto, TurnResponseDto } from '../api.types';
import { firstValueFrom } from 'rxjs';
import { ApiService } from '../api.service';
import { HttpErrorResponse } from '@angular/common/http';
import { RememberedSessionsService } from './remembered-sessions.service';

interface PlaySessionState {
  sessionId: string;
  snapshot: TurnResponseDto | null;
  blockedReason?: 'missing' | 'finished';
  log: PlayLogEntry[];
}

interface PlayLogEntry {
  id: number;
  kind: 'scene' | 'player' | 'output';
  text: string;
}

@Injectable({ providedIn: 'root' })
export class PlaySessionService {
  private readonly currentState = signal<PlaySessionState | null>(null);

  readonly state = this.currentState.asReadonly();

  private readonly turnPending = signal(false);
  private readonly turnErrorMessage = signal('');
  readonly sending = this.turnPending.asReadonly();
  readonly turnError = this.turnErrorMessage.asReadonly();
  private nextLogId = 0;

  constructor(
    private readonly api: ApiService,
    private readonly rememberedSessions: RememberedSessionsService,
  ) {}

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
      log: [
        this.createLogEntry('scene', response.currentSceneName),
        ...response.outputs.map((text) => this.createLogEntry('output', text)),
      ],
    });
    this.rememberedSessions.remember(response.sessionId);
    return true;
  }

  openSession(sessionId: string): void {
    if (this.currentState()?.sessionId === sessionId) {
      return;
    }

    this.currentState.set({ sessionId, snapshot: null, log: [] });
  }

  async submit(rawMessage: string): Promise<boolean> {
    const session = this.currentState();
    const message = rawMessage.trim();

    if (
      !session ||
      !message ||
      this.sending() ||
      session.blockedReason ||
      session.snapshot?.finished
    ) {
      return false;
    }

    this.turnPending.set(true);
    this.turnErrorMessage.set('');

    try {
      const snapshot = await firstValueFrom(
        this.api.turn(session.sessionId, { message }),
      );

      if (this.currentState() !== session) {
        return false;
      }

      if (!this.isValidSnapshot(snapshot)) {
        this.turnErrorMessage.set('A szerver érvénytelen választ adott.');
        return false;
      }

      const log = [
        ...session.log,
        this.createLogEntry('player', message),
        ...snapshot.outputs.map((text) => this.createLogEntry('output', text)),
      ];

      if (session.snapshot?.currentSceneName !== snapshot.currentSceneName) {
        log.push(this.createLogEntry('scene', snapshot.currentSceneName));
      }

      this.currentState.set({
        sessionId: session.sessionId,
        snapshot,
        log,
      });
      this.rememberedSessions.remember(session.sessionId);
      return true;
    } catch (error: unknown) {
      if (this.currentState() !== session) {
        return false;
      }

      if (error instanceof HttpErrorResponse) {
        const code = error.error?.code;

        if (error.status === 404 && code === 'SESSION_NOT_FOUND') {
          this.currentState.set({ ...session, blockedReason: 'missing' });
          this.turnErrorMessage.set(
            'A szerver nem találja ezt a munkamenetet.',
          );
          return false;
        }

        if (error.status === 409 && code === 'SESSION_FINISHED') {
          this.currentState.set({ ...session, blockedReason: 'finished' });
          this.turnErrorMessage.set(
            'A szerver szerint ez a játék már véget ért.',
          );
          return false;
        }

        if (error.status === 422 && code === 'UNKNOWN_INTENT') {
          this.turnErrorMessage.set(
            'Próbáld másképp megfogalmazni, mit szeretnél tenni.',
          );
          return false;
        }
      }

      this.turnErrorMessage.set(
        'Az üzenet feldolgozása sikertelen. Próbáld újra.',
      );
      return false;
    } finally {
      this.turnPending.set(false);
    }
  }

  private isValidSnapshot(response: TurnResponseDto): boolean {
    return (
      !!response &&
      typeof response.currentSceneName === 'string' &&
      typeof response.finished === 'boolean' &&
      Array.isArray(response.outputs) &&
      response.outputs.every((output) => typeof output === 'string') &&
      Array.isArray(response.inventory) &&
      response.inventory.every(
        (entry) =>
          typeof entry?.itemName === 'string' &&
          Number.isInteger(entry.quantity) &&
          entry.quantity > 0,
      ) &&
      Array.isArray(response.availableIntents) &&
      response.availableIntents.every(
        (intent) =>
          typeof intent?.name === 'string' &&
          typeof intent.description === 'string',
      )
    );
  }

  private createLogEntry(
    kind: PlayLogEntry['kind'],
    text: string,
  ): PlayLogEntry {
    return { id: this.nextLogId++, kind, text };
  }
}
