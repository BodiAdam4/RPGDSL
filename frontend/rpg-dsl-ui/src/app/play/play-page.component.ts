import {
  afterNextRender,
  Component,
  ElementRef,
  inject,
  Injector,
  ViewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { PlaySessionService } from './play-session.service';
import { parseDialogue } from './game-output-view';

@Component({
  selector: 'app-play-page',
  standalone: true,
  imports: [FormsModule, RouterLink],
  templateUrl: './play-page.component.html',
  styleUrl: './play-page.component.scss',
})
export class PlayPageComponent {
  message = '';
  readonly parseDialogue = parseDialogue;
  @ViewChild('gameLog') private gameLog?: ElementRef<HTMLElement>;

  private readonly injector = inject(Injector);
  private followLog = true;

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
        this.followLog = true;
      }

      this.session.openSession(sessionId);
    });
  }

  get canSubmit(): boolean {
    const state = this.session.state();

    return (
      state !== null &&
      /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(state.sessionId) &&
      !state.blockedReason &&
      !state.snapshot?.finished &&
      !this.session.sending() &&
      this.message.trim().length > 0
    );
  }

  async submit(): Promise<void> {
    if (!this.canSubmit) {
      return;
    }

    const submittedMessage = this.message;
    const accepted = await this.session.submit(submittedMessage);

    if (!accepted) {
      return;
    }

    if (this.message === submittedMessage) {
      this.message = '';
    }

    const updatedSession = this.session.state();

    afterNextRender(
      () => {
        const log = this.gameLog?.nativeElement;
        if (log && this.followLog && this.session.state() === updatedSession) {
          log.scrollTop = log.scrollHeight;
        }
      },
      { injector: this.injector },
    );
  }

  rememberLogPosition(log: HTMLElement): void {
    const distanceFromBottom =
      log.scrollHeight - log.scrollTop - log.clientHeight;
    this.followLog = distanceFromBottom <= 32;
  }
}
