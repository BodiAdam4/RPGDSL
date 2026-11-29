import type { Text } from '@codemirror/state';
import type { DiagnosticDto } from '../api.types';

export function diagnosticOffset(
  doc: Text,
  diagnostic: DiagnosticDto,
): number | null {
  const { line, character } = diagnostic;

  if (
    !Number.isInteger(line) || line < 1 || line > doc.lines ||
    !Number.isInteger(character) || character < 1
  ) {
    return null;
  }

  const editorLine = doc.line(line);
  const offsetInLine = character - 1;

  return offsetInLine <= editorLine.length
    ? editorLine.from + offsetInLine
    : null;
}