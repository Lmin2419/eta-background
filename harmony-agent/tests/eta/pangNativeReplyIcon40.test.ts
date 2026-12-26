import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const media = (name: string): string => readFileSync(new URL(`../../entry/src/main/resources/base/media/${name}.svg`, import.meta.url), 'utf8');
// The generators now write the notice inside <svg>; only the line break after it may differ.
const compact = (svg: string): string => svg.replace(/^(<svg\b[^>]*><!--[\s\S]*?-->)\n/, '$1');

test('native reply SVG resources retain original artwork and attribution', () => {
  for (const [source, candidate] of [
    ['ic_rounded_content_copy', 'pang_native_reply_content_copy'],
    ['ic_rounded_check', 'pang_native_reply_check'],
    ['ic_rounded_refresh', 'pang_native_reply_refresh'],
    ['ic_rounded_delete', 'pang_native_reply_delete'],
  ]) {
    const normalized = media(candidate);
    assert.match(normalized, /^<svg\b[^>]*width="24" height="24" viewBox="0 0 24 24">/);
    assert.match(normalized, /<path fill="#000000" d="/);
    assert.equal(normalized.replace(/^(<svg\b[^>]*>)\n(<!--[\s\S]*?-->)\n/, '$1$2')
      .replace(' fill="#000000"', ''), compact(media(source)));
  }
});
