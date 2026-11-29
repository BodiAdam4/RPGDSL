import { Component } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { PlaySessionService } from './play-session.service';

@Component({
  selector: 'app-play-page',
  standalone: true,
  template: `
    <h1>Játék</h1>

    @if (session.state()?.snapshot; as snapshot) {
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
    } @else {
      <p>A játékállás az első játékosi válasz után jelenik meg.</p>
    }
  `,
})
export class PlayPageComponent {
  constructor(
    route: ActivatedRoute,
    readonly session: PlaySessionService,
  ) {
    route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      const sessionId = params.get('sessionId');
      if (sessionId !== null) {
        this.session.openSession(sessionId);
      }
    });
  }
}