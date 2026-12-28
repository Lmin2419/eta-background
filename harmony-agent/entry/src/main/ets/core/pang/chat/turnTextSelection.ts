// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TurnTextSelection.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentChatMessageUi } from '../../eta/model/conversation';

export interface TurnSegment { text: string; thinking: boolean }
export interface TurnTextSource { read: (messageId: string, content: string) => TurnSegment[] }

/** Use the displayed messages. Tool summaries, notices and nearby turns are never copied. */
export function turnSegments(messages: readonly AgentChatMessageUi[], answerId: string,
  expectedContent: string): TurnSegment[] {
  const index = messages.findIndex(item => item.id === answerId);
  if (index < 0) return [];
  const answer = messages[index];
  if (answer.kind !== 'assistant' || answer.content !== expectedContent) return [];

  let start = index;
  let end = index;
  // An individually deleted question leaves an unpaired answer. Its missing
  // user row must not merge two independent turns into one selection.
  if (answer.unpaired) {
    const thinkingId = answerId.replace(/-assistant$/, '-thinking');
    while (start > 0 && messages[start - 1].kind === 'tool') start--;
    if (start > 0 && messages[start - 1].kind === 'thinking' && messages[start - 1].id === thinkingId) start--;
  } else {
    while (start > 0 && messages[start - 1].kind !== 'user') start--;
    while (end + 1 < messages.length && messages[end + 1].kind !== 'user') {
      const candidate = messages[end + 1];
      if (candidate.kind === 'assistant' && candidate.unpaired) {
        // The preceding thought and tool records belong to this orphan too.
        const thinkingId = candidate.id.replace(/-assistant$/, '-thinking');
        while (end > index && messages[end].kind === 'tool') end--;
        if (end > index && messages[end].kind === 'thinking' && messages[end].id === thinkingId) end--;
        break;
      }
      end++;
    }
  }
  const result: TurnSegment[] = [];
  for (let i = start; i <= end; i++) {
    const message = messages[i];
    if (message.kind !== 'assistant' && message.kind !== 'thinking') continue;
    const text = message.content.trim();
    if (text) result.push({ text, thinking: message.kind === 'thinking' });
  }
  return result;
}

export function turnPlainText(segments: readonly TurnSegment[], includeThinking: boolean): string {
  return segments.filter(s => includeThinking || !s.thinking).map(s => s.text).join('\n\n');
}
