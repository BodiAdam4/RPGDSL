import {
  defaultHighlightStyle,
  StreamLanguage,
  syntaxHighlighting,
} from '@codemirror/language';
import type { StringStream } from '@codemirror/language';

const keywords = new Set([
  'initPrompt', 'items', 'stackable', 'item', 'is', 'description',
  'actors', 'actor', 'vars', 'start', 'rules', 'rule', 'chance',
  'requires', 'success', 'fail', 'world', 'scenes', 'scene', 'present',
  'on', 'enter', 'exit', 'intents', 'intent', 'end',
  'give', 'consume', 'add', 'to', 'subtract', 'from', 'multiply', 'by',
  'divide', 'narrate', 'random', 'says', 'go', 'use', 'as',
  'and', 'or', 'has', 'does', 'not', 'have',
  'less', 'than', 'greater', 'equal', 'at', 'least', 'most',
]);

interface TokenizerState {
  mode: 'code' | 'string' | 'blockComment';
}

function readString(stream: StringStream, state: TokenizerState): string {
  while (!stream.eol()) {
    const character = stream.next();

    if (character === '\\') {
      stream.next();
    } else if (character === '"') {
      state.mode = 'code';
      break;
    }
  }

  return 'string';
}

function readBlockComment(stream: StringStream, state: TokenizerState): string {
  if (stream.skipTo('*/')) {
    stream.match('*/');
    state.mode = 'code';
  } else {
    stream.skipToEnd();
  }

  return 'comment';
}

const rpgDslLanguage = StreamLanguage.define<TokenizerState>({
  startState: () => ({ mode: 'code' }),

  token(stream, state) {
    if (state.mode === 'string') {
      return readString(stream, state);
    }

    if (state.mode === 'blockComment') {
      return readBlockComment(stream, state);
    }

    if (stream.eatSpace()) {
      return null;
    }

    if (stream.match('//')) {
      stream.skipToEnd();
      return 'comment';
    }

    if (stream.match('/*')) {
      state.mode = 'blockComment';
      return readBlockComment(stream, state);
    }

    if (stream.eat('"')) {
      state.mode = 'string';
      return readString(stream, state);
    }

    if (stream.match(/^[0-9]+/)) {
      return 'number';
    }

    if (stream.match(/^[a-zA-Z_áéíóöőúüűÁÉÍÓÖŐÚÜŰ][a-zA-Z0-9_áéíóöőúüűÁÉÍÓÖŐÚÜŰ]*/)) {
      const word = stream.current();

      if (word === 'true' || word === 'false') {
        return 'bool';
      }

      return keywords.has(word) ? 'keyword' : null;
    }

    stream.next();
    return null;
  },
});

export const rpgDslHighlighting = [
  rpgDslLanguage,
  syntaxHighlighting(defaultHighlightStyle),
];