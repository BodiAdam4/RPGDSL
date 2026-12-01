import { Injectable, signal } from '@angular/core';
import { normalizeSessionId } from './session-id';

interface RememberedSession {
  id: string;
  name: string;
}

const storageKey = 'rpg-dsl.remembered-sessions.v1';

@Injectable({ providedIn: 'root' })
export class RememberedSessionsService {
  private readonly savedSessions = signal(this.load());
  readonly sessions = this.savedSessions.asReadonly();

  remember(rawId: string, name?: string): boolean {
    const id = normalizeSessionId(rawId);
    if (id === null) {
      return false;
    }

    const sessions = this.savedSessions();
    const existing = sessions.find(session => session.id === id);

    return this.save([
      { id, name: name?.trim() || existing?.name || '' },
      ...sessions.filter(session => session.id !== id),
    ]);
  }

  remove(id: string): void {
    this.save(this.savedSessions().filter(session => session.id !== id));
  }

  private load(): RememberedSession[] {
    try {
      const saved: unknown = JSON.parse(localStorage.getItem(storageKey) ?? '[]');
      if (!Array.isArray(saved)) {
        return [];
      }

      const sessions = new Map<string, RememberedSession>();

      for (const entry of saved) {
        const rawId = typeof entry === 'string' ? entry : entry?.id;
        const id = typeof rawId === 'string' ? normalizeSessionId(rawId) : null;

        if (id !== null && !sessions.has(id)) {
          const name = typeof entry?.name === 'string' ? entry.name.trim() : '';
          sessions.set(id, { id, name });
        }
      }

      return [...sessions.values()];
    } catch {
      return [];
    }
  }

  private save(sessions: RememberedSession[]): boolean {
    this.savedSessions.set(sessions);

    try {
      localStorage.setItem(storageKey, JSON.stringify(sessions));
      return true;
    } catch {
      return false;
    }
  }
}