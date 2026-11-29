import { Component } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { PlaySessionService } from './play-session.service';

@Component({
  selector: 'app-play-page',
  standalone: true,
  imports: [FormsModule, RouterLink],
  template: `
    <h1>Játék</h1>

    @if (session.state(); as state) {
      @if (state.snapshot; as snapshot) {
        <h2>{{ snapshot.currentSceneName }}</h2>

        @for (output of snapshot.outputs; track $index) {
          <p>{{ output }}</p>
        }

        <h3>Tárgykészlet</h3>
        <ul>
          @for (item of snapshot.inventory; track $index) {
            <li>{{ item.itemName }} × {{ item.quantity }}</li>
          } @empty {
            <li>Nincs nálad tárgy.</li>
          }
        </ul>
      } @else if (!state.blockedReason) {
        <p>A játékállás az első üzenetedre érkező válasz után jelenik meg.</p>
      }

      @if (session.turnError(); as error) {
        <p role="alert">{{ error }}</p>
      }

      @if (state.blockedReason) {
        <p><a routerLink="/play">Vissza a munkamenetekhez</a></p>
        <p><a routerLink="/editor">Új játék indítása</a></p>
      } @else if (state.snapshot?.finished) {
        <p role="status">A játék véget ért.</p>
      } @else {
        <form (ngSubmit)="submit()">
          <label for="player-message">Mit teszel?</label>
          <input
            id="player-message"
            name="message"
            type="text"
            [(ngModel)]="message"
            [readOnly]="session.sending()"
          />
          <button type="submit" [disabled]="!canSubmit">
            {{ session.sending() ? 'Küldés…' : 'Küldés' }}
          </button>
        </form>
      }
    }
  `,
})
export class PlayPageComponent {
  message = '';

  constructor(
    route: ActivatedRoute,
    readonly session: PlaySessionService,
  ) {
    route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      const sessionId = params.get('sessionId');
      if (sessionId === null) {
        return;
      }

      if (this.session.state()?.sessionId !== sessionId) {
        this.message = '';
      }

      this.session.openSession(sessionId);
    });
  }

  get canSubmit(): boolean {
    const state = this.session.state();

    return state !== null
      && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(state.sessionId)
      && !state.blockedReason
      && !state.snapshot?.finished
      && !this.session.sending()
      && this.message.trim().length > 0;
  }

  async submit(): Promise<void> {
    if (!this.canSubmit) {
      return;
    }

    const submittedMessage = this.message;
    const accepted = await this.session.submit(submittedMessage);

    if (accepted && this.message === submittedMessage) {
      this.message = '';
    }
  }
}