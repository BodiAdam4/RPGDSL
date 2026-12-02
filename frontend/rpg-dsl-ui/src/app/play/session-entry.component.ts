import { Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { normalizeSessionId } from './session-id';
import { RememberedSessionsService } from './remembered-sessions.service';

@Component({
  selector: 'app-session-entry',
  standalone: true,
  imports: [FormsModule, RouterLink],
  templateUrl: './session-entry.component.html',
  styleUrl: './session-entry.component.scss',
})
export class SessionEntryComponent {
  sessionIdInput = '';
  error = '';

  constructor(
    private readonly router: Router,
    readonly rememberedSessions: RememberedSessionsService,
  ) {}

  openSession(): void {
    const sessionId = normalizeSessionId(this.sessionIdInput);

    if (sessionId === null) {
      this.error = 'Adj meg egy érvényes munkamenet-azonosítót.';
      return;
    }

    this.error = '';
    void this.router.navigate(['/play', sessionId]);
  }
}
