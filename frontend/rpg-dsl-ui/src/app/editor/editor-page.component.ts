import {
  AfterViewInit,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  OnDestroy,
  ViewChild,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Compartment,EditorState } from '@codemirror/state';
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands';
import {
  drawSelection,
  dropCursor,
  EditorView,
  highlightActiveLine,
  highlightActiveLineGutter,
  keymap,
  lineNumbers,
  rectangularSelection
} from '@codemirror/view';
import { ApiService } from '../api.service';
import { finalize } from 'rxjs';
import {
  ApiErrorDto,
  AvailableIntentDto,
  DiagnosticDto,
  InventoryEntryDto,
  TurnResponseDto
} from '../api.types';
import { EditorDraftService } from './editor-draft.service';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { PlaySessionService } from '../play/play-session.service';
import { rpgDslHighlighting } from './rpg-dsl-language';
import { diagnosticOffset } from './editor-diagnostics';
import { linter, setDiagnostics } from '@codemirror/lint';
import type { Diagnostic as EditorDiagnostic } from '@codemirror/lint';

type ChatMsg = { from: 'user' | 'system'; text: string };

@Component({
  selector: 'app-editor-page',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './editor-page.component.html',
  styleUrl: './editor-page.component.scss'
})
export class EditorPageComponent implements AfterViewInit, OnDestroy {
  @ViewChild('editorHost', { static: true }) private editorHost?: ElementRef<HTMLDivElement>;

  diagnostics: DiagnosticDto[] = [];
  validating = false;
  starting = false;
  sending = false;
  sessionId: string | null = null;
  currentSceneName: string | null = null;
  inventory: InventoryEntryDto[] = [];
  availableIntents: AvailableIntentDto[] = [];
  finished = false;
  private readonly router = inject(Router);
  private readonly playSession = inject(PlaySessionService);
  private readonly destroyRef = inject(DestroyRef);
  startError = '';
  private sourceRevision = 0;
  private validatedRevision: number | null = null;
  private readonly editorAccess = new Compartment();
  private validationFailed = false;

  get hasValidationResult(): boolean {
    return this.validatedRevision === this.sourceRevision;
  }

  get validationStatus(): string {
  if (this.validating) {
    return 'Ellenőrzés folyamatban…';
  }
  if (this.validationFailed) {
    return 'Az ellenőrzés sikertelen. Próbáld újra.';
  }
  if (!this.hasValidationResult) {
    return 'A kód még nincs ellenőrizve.';
  }

  const errors = this.diagnostics.filter(d => d.severity === 'ERROR').length;
  return errors > 0 ? `Hibák száma: ${errors}.` : 'A kód érvényes.';
}

  get canStart(): boolean {
    return this.hasValidationResult
      && !this.diagnostics.some(diagnostic => diagnostic.severity === 'ERROR')
      && !this.validating
      && !this.starting
      && !this.sending;
  }

  get canSend(): boolean {
    return this.sessionId !== null && !this.finished && !this.starting && !this.sending;
  }

  chatInput = '';
  chat: ChatMsg[] = [];
  private editorView?: EditorView;

  constructor(private api: ApiService, private draftService: EditorDraftService) {}

  get source(): string {
    return this.draftService.source;
  }
  ngAfterViewInit(): void {
    if (!this.editorHost?.nativeElement) {
      return;
    }

    this.editorView = new EditorView({
      parent: this.editorHost.nativeElement,
      state: EditorState.create({
        doc: this.source,
        extensions: [
          lineNumbers(),
          highlightActiveLineGutter(),
          history(),
          drawSelection(),
          dropCursor(),
          EditorState.allowMultipleSelections.of(true),
          rectangularSelection(),
          highlightActiveLine(),
          keymap.of([
            indentWithTab,
            ...defaultKeymap,
            ...historyKeymap
          ]),
          EditorView.lineWrapping,
          ...rpgDslHighlighting,
          this.editorAccess.of([
            EditorState.readOnly.of(false),
            EditorView.editable.of(true),
          ]),
          linter(null),
          EditorState.transactionExtender.of((transaction) =>
            transaction.docChanged ? setDiagnostics(transaction.startState, []) : null,
          ),
          EditorView.theme({
            '&': {
              height: '100%',
              outline: 'none'
            },
            '.cm-gutters': {
              backgroundColor: '#f9fafc',
              border: 'none'
            },
            '.cm-content': {
              padding: '12px 0'
            },
            '.cm-line': {
              padding: '0 12px'
            },
            '.cm-scroller': {
              fontFamily: 'inherit'
            },
            '.cm-gutterElement': {
              padding: '0 10px 0 12px'
            }
          }),
          EditorView.updateListener.of((update) => {
            if (update.docChanged) {
              this.draftService.source = update.state.doc.toString();
              this.sourceRevision++;
              this.diagnostics = [];
              this.startError = '';
              this.validationFailed = false;
            }
          })
        ]
      })
    });
  }

  ngOnDestroy(): void {
    this.editorView?.destroy();
    this.editorView = undefined;
  }

  validate(): void {
    if (this.validating || this.starting) {
      return;
    }

    this.validationFailed = false;

    const revision = this.sourceRevision;
    this.validating = true;
    this.validatedRevision = null;
    this.diagnostics = [];

    this.updateEditorDiagnostics([]);

    this.api.validate({ source: this.source })
        .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => { this.validating = false; }),
      )
      .subscribe({
        next: (response) => {
          if (revision === this.sourceRevision) {
            if (!Array.isArray(response?.diagnostics)) {
              this.validationFailed = true;
              return;
            }
            this.diagnostics = response.diagnostics;
            this.validatedRevision = revision;
            this.updateEditorDiagnostics(this.diagnostics);
          }
        },
        error: () => {
          if (revision === this.sourceRevision) {
            this.validationFailed = true;
          }
        },
      });
  }

  start(): void {
    if (!this.canStart) { return; }

    this.starting = true;
    this.setEditorReadOnly(true);
    this.startError = '';

    this.api.start({ source: this.source })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => { this.starting = false; this.setEditorReadOnly(false); }),
      )
      .subscribe({
        next: (response) => {
          if (!this.playSession.acceptStart(response)) {
            this.startError = 'A játék indítása érvénytelen választ adott.';
            return;
          }

          void this.router.navigate(['/play', response.sessionId]);
        },
        error: (error: unknown) => {
          const diagnostics = this.extractDiagnostics(error);
          if (diagnostics?.length) {
            this.diagnostics = diagnostics;
            this.updateEditorDiagnostics(diagnostics);
            return;
          }

          this.startError = 'A játék indítása sikertelen.';
        },
      });
  }

  send(): void {
    const sessionId = this.sessionId;
    const message = this.chatInput.trim();
    if (sessionId === null || !this.canSend || !message) {
      return;
    }

    this.sending = true;
    this.chat.push({ from: 'user', text: message });
    this.chatInput = '';

    this.api.turn(sessionId, { message })
      .pipe(finalize(() => { this.sending = false; }))
      .subscribe({
        next: (response) => {
          if (!this.applySnapshot(response)) {
            this.appendOutputs(['A játék érvénytelen választ adott.']);
            return;
          }

          this.appendOutputs(response.outputs);
        },
        error: (error: { status?: number; error?: ApiErrorDto } | null) => {
          if (error?.status === 404 && error.error?.code === 'SESSION_NOT_FOUND') {
            this.sessionId = null;
            this.appendOutputs(['A játékmenet már nem érhető el. Indíts új játékot.']);
            return;
          }

          this.appendOutputs(['Az üzenet feldolgozása sikertelen.']);
        }
      });
  }

  severityClass(d: DiagnosticDto): string {
    return d.severity === 'ERROR' ? 'err' : d.severity === 'WARN' ? 'warn' : 'info';
  }

  canJumpToDiagnostic(diagnostic: DiagnosticDto): boolean {
    const view = this.editorView;
    return view !== undefined && diagnosticOffset(view.state.doc, diagnostic) !== null;
  }

  jumpToDiagnostic(diagnostic: DiagnosticDto): void {
    const view = this.editorView;
    if (!view) {
      return;
    }

    const position = diagnosticOffset(view.state.doc, diagnostic);
    if (position === null) {
      return;
    }

    view.dispatch({
      selection: { anchor: position },
      scrollIntoView: true,
    });
    view.focus();
  }

  private updateEditorDiagnostics(diagnostics: DiagnosticDto[]): void {
    const view = this.editorView;
    if (!view) {
      return;
    }

    const doc = view.state.doc;
    const marks: EditorDiagnostic[] = [];

    for (const diagnostic of diagnostics) {
      const from = diagnosticOffset(doc, diagnostic);
      if (from === null || diagnostic.code === 'VALIDATION_OK') {
        continue;
      }

      const line = doc.line(diagnostic.line);
      const codePoint = line.text.codePointAt(from - line.from);
      const length = codePoint === undefined ? 0 : codePoint > 0xffff ? 2 : 1;

      marks.push({
        from,
        to: from + length,
        severity: diagnostic.severity === 'ERROR' ? 'error'
          : diagnostic.severity === 'WARN' ? 'warning'
          : 'info',
        message: diagnostic.message,
      });
    }

    view.dispatch(setDiagnostics(view.state, marks));
  }

  private extractDiagnostics(err: unknown): DiagnosticDto[] | null {
    const diagnostics = (err as { error?: { diagnostics?: DiagnosticDto[] } })?.error?.diagnostics;
    return Array.isArray(diagnostics) ? diagnostics : null;
  }

  private extractErrorMessage(err: unknown): string {
    const httpError = err as { error?: { message?: string }; message?: string };
    return httpError?.error?.message ?? httpError?.message ?? String(err);
  }

  private resetSession(): void {
    this.sessionId = null;
    this.currentSceneName = null;
    this.inventory = [];
    this.availableIntents = [];
    this.finished = false;
    this.chatInput = '';
    this.chat = [];
  }

  private applySnapshot(response: TurnResponseDto): boolean {
    if (
      !response ||
      typeof response.currentSceneName !== 'string' ||
      typeof response.finished !== 'boolean' ||
      !Array.isArray(response.outputs) ||
      !response.outputs.every((output) => typeof output === 'string') ||
      !Array.isArray(response.inventory) ||
      !response.inventory.every((entry) =>
        typeof entry?.itemName === 'string' && typeof entry.quantity === 'number'
      ) ||
      !Array.isArray(response.availableIntents) ||
      !response.availableIntents.every((intent) =>
        typeof intent?.name === 'string' && typeof intent.description === 'string'
      )
    ) {
      return false;
    }

    this.currentSceneName = response.currentSceneName;
    this.inventory = response.inventory;
    this.availableIntents = response.availableIntents;
    this.finished = response.finished;
    return true;
  }

  private appendOutputs(outputs: string[]): void {
    for (const text of outputs) {
      this.chat.push({ from: 'system', text });
    }
  }
  private setEditorReadOnly(readOnly: boolean): void {
    this.editorView?.dispatch({
      effects: this.editorAccess.reconfigure([
        EditorState.readOnly.of(readOnly),
        EditorView.editable.of(!readOnly),
      ]),
    });
  }
}
