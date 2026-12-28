// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatBody.kt
// and ui/markdown/MarkdownContent.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { MarkdownBlock } from './markdownModel';
import { markdownBlockGap } from './markdownStylePolicy';

// Group top-level blocks from the existing parser, never fragments of raw GFM.
// This is a ListItem size, not a reply length limit. The final item keeps the
// message ID and its mounted StreamingMarkdown across appends.
const BLOCKS_PER_ITEM = 12;
export function mayNeedReplyPages(content: string): boolean {
  let cursor = 0;
  for (let row = 0; row < BLOCKS_PER_ITEM; row++) {
    cursor = content.indexOf('\n', cursor);
    if (cursor < 0) return false;
    cursor++;
  }
  return true;
}
export function replyTailStart(blocks: MarkdownBlock[]): number {
  return Math.floor(Math.max(0, blocks.length - 1) / BLOCKS_PER_ITEM) * BLOCKS_PER_ITEM;
}

export interface ReplyPage {
  start: number;
  gap: number;
  // The tail is drawn from the live render session, not a second copy.
  prefix?: MarkdownBlock[];
}

export class ReplyPages {
  private pages = new Map<string, ReplyPage[]>();
  get(id: string): ReplyPage[] | undefined { return this.pages.get(id); }
  clear(): void { this.pages.clear(); }
  retain(ids: Set<string>): void {
    for (const id of this.pages.keys()) if (!ids.has(id)) this.pages.delete(id);
  }

  // Notify the list only if the prefix or the boundary changed. Streaming
  // inside the last group is handled by StreamingMarkdown's own subscription.
  update(id: string, blocks: MarkdownBlock[]): boolean {
    const tail = replyTailStart(blocks);
    if (!tail) return this.pages.delete(id);
    const previous = this.pages.get(id);
    const next: ReplyPage[] = [];
    for (let start = 0; start <= tail; start += BLOCKS_PER_ITEM) {
      const old = previous?.[next.length];
      const gap = markdownBlockGap(start ? blocks[start - 1] : null, blocks[start], 'Answer');
      const prefix = start < tail ? blocks.slice(start, start + BLOCKS_PER_ITEM) : undefined;
      // A later link definition or an edit can change earlier spans at the
      // same offset. Retain the old page only when its content also agrees.
      if (old && old.gap === gap && JSON.stringify(old.prefix) === JSON.stringify(prefix)) {
        next.push(old);
      } else {
        next.push({ start, gap, prefix });
      }
    }
    if (previous?.length === next.length && next.every((value, index) => value === previous[index])) return false;
    this.pages.set(id, next);
    return true;
  }
}
