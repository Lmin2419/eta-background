// Deterministic local title from the already accepted first message only.
// Preserve the legacy 32 UTF-16-unit limit without splitting a Unicode code point.
export function localConversationTitle(request: string): string {
  const normalized = request.trim().replace(/\s+/g,' ');
  let prefix = '';
  for (const point of normalized) {
    if (prefix.length + point.length > 32) break;
    prefix += point;
  }
  if (prefix.length < normalized.length && /[A-Za-z0-9]$/.test(prefix) &&
      /[A-Za-z0-9]/.test(normalized.charAt(prefix.length))) {
    // Prefer a readable English word break when this would not erase most of the title.
    // Chinese text and a long individual word still use the original bounded prefix.
    const space = prefix.lastIndexOf(' ');
    if (space >= 16) prefix = prefix.slice(0,space);
  }
  return prefix.trimEnd();
}
