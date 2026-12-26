import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const media = (name: string): string => readFileSync(new URL(`../../entry/src/main/resources/base/media/${name}.svg`, import.meta.url), 'utf8');
// The generators now write the notice inside <svg>; only the line break after it may differ.
const compact = (svg: string): string => svg.replace(/^(<svg\b[^>]*><!--[\s\S]*?-->)\n/, '$1');

test('native hub and composer SVG files retain all original artwork and attribution', () => {
  for (const [source, candidate] of [
    ['pang_symbol_chat_filled', 'pang_native_chat_filled'],
    ['pang_symbol_chat', 'pang_native_chat'],
    ['pang_symbol_folder_filled', 'pang_native_folder_filled'],
    ['pang_symbol_folder', 'pang_native_folder'],
    ['pang_symbol_image_filled', 'pang_native_image_filled'],
    ['pang_symbol_image', 'pang_native_image'],
    ['pang_symbol_task_alt', 'pang_native_task_alt'],
    ['ic_rounded_stop', 'pang_native_stop'],
    ['ic_rounded_arrow_upward', 'pang_native_arrow_upward'],
    ['ic_rounded_dns', 'pang_native_dns'],
  ]) {
    const original = compact(media(source));
    const normalized = media(candidate);
    assert.match(normalized, /^<svg\b[^>]*width="24" height="24" viewBox="[^"]+">/);
    assert.match(normalized, /<path fill="#000000" d="/);
    let restored = normalized.replace(/^(<svg\b[^>]*>)\n(<!--[\s\S]*?-->)\n/, '$1$2');
    if (!original.includes('<path fill="#000000"')) {
      restored = restored.replace(' fill="#000000"', '');
    }
    assert.equal(restored, original);
  }
});
