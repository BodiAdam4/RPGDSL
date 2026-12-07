import {
  AfterViewInit,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  OnDestroy,
  ViewChild,
  ChangeDetectorRef
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { Compartment, EditorState, MapMode } from '@codemirror/state';
import {
  defaultKeymap,
  history,
  historyKeymap,
  indentWithTab,
} from '@codemirror/commands';
import {
  drawSelection,
  dropCursor,
  EditorView,
  highlightActiveLine,
  highlightActiveLineGutter,
  keymap,
  lineNumbers,
  rectangularSelection,
} from '@codemirror/view';
import { ApiService } from '../api.service';
import { finalize } from 'rxjs';
import { DiagnosticDto } from '../api.types';
import { EditorDraftService } from './editor-draft.service';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { PlaySessionService } from '../play/play-session.service';
import { rpgDslHighlighting } from './rpg-dsl-language';
import { diagnosticOffset } from './editor-diagnostics';
import { linter, setDiagnostics } from '@codemirror/lint';
import type { Diagnostic as EditorDiagnostic } from '@codemirror/lint';
import type { ViewUpdate } from '@codemirror/view';

@Component({
  selector: 'app-editor-page',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './editor-page.component.html',
  styleUrl: './editor-page.component.scss',
})
export class EditorPageComponent implements AfterViewInit, OnDestroy {
  @ViewChild('editorHost', { static: true })
  private editorHost?: ElementRef<HTMLDivElement>;

  diagnostics: DiagnosticDto[] = [];
  validating = false;
  starting = false;
  private readonly router = inject(Router);
  private readonly playSession = inject(PlaySessionService);
  private readonly destroyRef = inject(DestroyRef);
  startError = '';
  private sourceRevision = 0;
  private validatedRevision: number | null = null;
  private readonly editorAccess = new Compartment();
  private validationFailed = false;
  private readonly diagnosticPositions = new Map<DiagnosticDto, number>();
  private readonly changeDetector = inject(ChangeDetectorRef);

  get hasValidationResult(): boolean {
  return this.validatedRevision !== null;
}

  get validationStatus(): string {
  const previousList = this.diagnostics.length > 0
    ? ' The list of previous diagnostics is shown below.'
    : '';

  if (this.validating) {
    return 'Validation in progress…' + previousList;
  }
  if (this.validationFailed) {
    return 'The validation failed. Please try again.' + previousList;
  }
  if (this.validatedRevision !== this.sourceRevision) {
    return 'The current code has not been validated yet.' + previousList;
  }

  const errors = this.diagnostics.filter((d) => d.severity === 'ERROR').length;
  return errors > 0 ? `Number of errors: ${errors}.` : 'The code is valid.';
}

  get canStart(): boolean {
  return (
    this.validatedRevision === this.sourceRevision &&
    !this.validationFailed &&
    !this.diagnostics.some((diagnostic) => diagnostic.severity === 'ERROR') &&
    !this.validating &&
    !this.starting
  );
}

  private editorView?: EditorView;

  constructor(
    private api: ApiService,
    private draftService: EditorDraftService,
  ) {}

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
          keymap.of([indentWithTab, ...defaultKeymap, ...historyKeymap]),
          EditorView.lineWrapping,
          ...rpgDslHighlighting,
          this.editorAccess.of([
            EditorState.readOnly.of(false),
            EditorView.editable.of(true),
          ]),
          linter(null),
          EditorState.transactionExtender.of((transaction) =>
            transaction.docChanged
              ? setDiagnostics(transaction.startState, [])
              : null,
          ),
          EditorView.theme({
            '&': {
              height: '100%',
              outline: 'none',
            },
            '.cm-gutters': {
              backgroundColor: '#f9fafc',
              border: 'none',
            },
            '.cm-content': {
              padding: '12px 0',
            },
            '.cm-line': {
              padding: '0 12px',
            },
            '.cm-scroller': {
              fontFamily: 'inherit',
            },
            '.cm-gutterElement': {
              padding: '0 10px 0 12px',
            },
          }),
          EditorView.updateListener.of((update) => {
            if (update.docChanged) {
              this.draftService.source = update.state.doc.toString();
              this.sourceRevision++;
              this.mapDiagnosticPositions(update);
              this.startError = '';
              this.validationFailed = false;
              this.changeDetector.markForCheck();
            }
          }),
        ],
      }),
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

    this.api
      .validate({ source: this.source })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.validating = false;
          this.changeDetector.markForCheck();
        }),
      )
      .subscribe({
        next: (response) => {
          if (revision !== this.sourceRevision) {
            return;
          }

          if (!Array.isArray(response?.diagnostics)) {
            this.validationFailed = true;
            return;
          }

          this.validatedRevision = revision;
          this.applyValidationDiagnostics(response.diagnostics);
        },
        error: () => {
          if (revision === this.sourceRevision) {
            this.validationFailed = true;
          }
        },
      });
  }

  start(): void {
    if (!this.canStart) {
      return;
    }

    this.starting = true;
    this.setEditorReadOnly(true);
    this.startError = '';

    this.api
      .start({ source: this.source })
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.starting = false;
          this.setEditorReadOnly(false);
          this.changeDetector.markForCheck();
        }),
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
          this.startError = diagnostics?.length
            ? diagnostics.map((diagnostic) => diagnostic.message).join(' ')
            : 'A játék indítása sikertelen.';
        },
      });
  }

  severityClass(d: DiagnosticDto): string {
    return d.severity === 'ERROR'
      ? 'err'
      : d.severity === 'WARN'
        ? 'warn'
        : 'info';
  }

  canJumpToDiagnostic(diagnostic: DiagnosticDto): boolean {
    return (
      this.editorView !== undefined && this.diagnosticPositions.has(diagnostic)
    );
  }

  jumpToDiagnostic(diagnostic: DiagnosticDto): void {
    const view = this.editorView;
    const position = this.diagnosticPositions.get(diagnostic);

    if (!view || position === undefined) {
      return;
    }

    view.dispatch({
      selection: { anchor: position },
      scrollIntoView: true,
    });
    view.focus();
  }

  private applyValidationDiagnostics(diagnostics: DiagnosticDto[]): void {
    this.diagnostics = diagnostics;
    this.diagnosticPositions.clear();
    const view = this.editorView;
    if (!view) {
      return;
    }

    const doc = view.state.doc;
    const marks: EditorDiagnostic[] = [];

    for (const diagnostic of diagnostics) {
      const from = diagnosticOffset(doc, diagnostic);
      if (from === null) {
        continue;
      }

      this.diagnosticPositions.set(diagnostic, from);

      if (diagnostic.code === 'VALIDATION_OK') {
        continue;
      }

      const line = doc.line(diagnostic.line);
      const codePoint = line.text.codePointAt(from - line.from);
      const length = codePoint === undefined ? 0 : codePoint > 0xffff ? 2 : 1;

      marks.push({
        from,
        to: from + length,
        severity:
          diagnostic.severity === 'ERROR'
            ? 'error'
            : diagnostic.severity === 'WARN'
              ? 'warning'
              : 'info',
        message: diagnostic.message,
      });
    }

    view.dispatch(setDiagnostics(view.state, marks));
  }

  private extractDiagnostics(err: unknown): DiagnosticDto[] | null {
    const diagnostics = (err as { error?: { diagnostics?: DiagnosticDto[] } })
      ?.error?.diagnostics;
    return Array.isArray(diagnostics) ? diagnostics : null;
  }

  private setEditorReadOnly(readOnly: boolean): void {
    this.editorView?.dispatch({
      effects: this.editorAccess.reconfigure([
        EditorState.readOnly.of(readOnly),
        EditorView.editable.of(!readOnly),
      ]),
    });
  }

  private mapDiagnosticPositions(update: ViewUpdate): void {
    for (const transaction of update.transactions) {
      if (!transaction.docChanged) {
        continue;
      }

      for (const [diagnostic, position] of this.diagnosticPositions) {
        const mode =
          position === transaction.startState.doc.length
            ? MapMode.TrackBefore
            : MapMode.TrackAfter;

        const mapped = transaction.changes.mapPos(position, 1, mode);

        if (mapped === null) {
          this.diagnosticPositions.delete(diagnostic);
        } else {
          this.diagnosticPositions.set(diagnostic, mapped);
        }
      }
    }
  }
}
