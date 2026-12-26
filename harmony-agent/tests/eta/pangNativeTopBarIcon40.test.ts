import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const media = (name: string): string => readFileSync(new URL(`../../entry/src/main/resources/base/media/${name}.svg`, import.meta.url), 'utf8');

test('native top-bar SVG experiment retains the original 24vp artwork and attribution', () => {
  for (const [source, candidate] of [
    ['ic_outlined_short_text', 'pang_native_topbar_history'],
    ['ic_outlined_more_horiz', 'pang_native_topbar_more'],
  ]) {
    const normalized = media(candidate);
    assert.match(normalized, /^<svg\b[^>]*width="24" height="24" viewBox="0 0 24 24">/);
    assert.match(normalized, /<path fill="#000000" d="/);
    // Reverse only the XML header relocation and explicit default black. This checks
    // every other byte, including the complete source path and license notice.
    const original = normalized.replace(/^(<svg\b[^>]*>)\n(<!--[\s\S]*?-->)\n/, '$2\n$1')
      .replace(' fill="#000000"', '');
    assert.equal(original, media(source));
  }
});
