export function parseDialogue(output: string): { speaker: string; text: string } | null {
  const match = /^([a-zA-Z_][a-zA-Z0-9_]*): ([\s\S]+)$/.exec(output);

  if (!match) {
    return null;
  }

  return { speaker: match[1], text: match[2] };
}