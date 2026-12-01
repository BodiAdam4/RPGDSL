export function normalizeSessionId(input: string): string | null {
  const id = input.trim().toLowerCase();
  const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

  return uuid.test(id) ? id : null;
}