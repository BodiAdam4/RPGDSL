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
import { normalizeSessionId } from './session-id';
import { RememberedSessionsService } from './remembered-sessions.service';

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
  private readonly rememberedSessions = inject(RememberedSessionsService);
  showSaveSessionForm = false;
  sessionName = '';
  saveSessionStatus = '';
  invalidSessionId = false;

  constructor(
    route: ActivatedRoute,
    readonly session: PlaySessionService,
  ) {
    route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      const sessionId = normalizeSessionId(params.get('sessionId') ?? '');
      this.invalidSessionId = sessionId === null;

      if (sessionId === null) {
        return;
      }

      if (this.session.state()?.sessionId !== sessionId) {
        this.message = '';
        this.followLog = true;
        this.showSaveSessionForm = false;
        this.sessionName = '';
        this.saveSessionStatus = '';
      }

      this.session.openSession(sessionId);
    });
  }

  get canSubmit(): boolean {
    const state = this.displayedSession;

    return (
      state !== null &&
      normalizeSessionId(state.sessionId) !== null &&
      !state.blockedReason &&
      !state.snapshot?.finished &&
      !this.session.sending() &&
      this.message.trim().length > 0
    );
  }

  get displayedSession() {
    return this.invalidSessionId ? null : this.session.state();
  }

  formatSceneName(name: string): string {
    return name.replace(/_+/g, ' ');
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
  openSaveSessionForm(sessionId: string): void {
    const id = normalizeSessionId(sessionId);
    const saved = this.rememberedSessions
      .sessions()
      .find((session) => session.id === id);

    this.sessionName = saved?.name ?? '';
    this.saveSessionStatus = '';
    this.showSaveSessionForm = true;
  }
  saveSessionName(sessionId: string): void {
    const name = this.sessionName.trim();
    const id = normalizeSessionId(sessionId);

    if (!name || id === null) {
      return;
    }

    const saved = this.rememberedSessions.remember(id, name);
    this.saveSessionStatus = saved
      ? `Mentve „${name}” néven.`
      : `„${name}” ebben a fülben megjegyezve. A böngésző nem tudta tartósan menteni.`;

    this.showSaveSessionForm = false;
    this.sessionName = '';
  }
}
