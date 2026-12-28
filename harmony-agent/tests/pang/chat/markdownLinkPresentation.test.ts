import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import type { MarkdownText } from '../../../entry/src/main/ets/core/eta/markdown/markdownModel';
import { inlineFormulaSpans } from '../../../entry/src/main/ets/core/pang/chat/inlineFormula';
import { currentMarkdownWebLink, visibleMarkdownWebLink } from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';

test('the formula renderer preserves exact link destinations and keeps adjacent mail and math inert', () => {
  const target = 'https://example.invalid/guide?q=1#part';
  const value: MarkdownText = {
    text: 'link $x^2$ mail',
    spans: [{ kind: 'link', start: 0, end: 4, url: target },
      { kind: 'link', start: 11, end: 15, url: 'mailto:fixture@example.invalid' }]
  };
  const spans = inlineFormulaSpans(value, value.text.length, [
    { delimiter: 'dollar', sourceStart: 5, sourceEnd: 10, textStart: 5, textEnd: 10, rawSource: '$x^2$', latex: 'x^2' }
  ]);
  assert.equal(spans.map(s => s.text).join(''), 'link x² mail');
  assert.deepEqual(spans.filter(s => visibleMarkdownWebLink(s) !== null).map(s => s.text), ['link']);
  assert.equal(currentMarkdownWebLink(target, spans), true);
  assert.equal(currentMarkdownWebLink(target, inlineFormulaSpans(value, 0, [])), false);
  assert.equal(currentMarkdownWebLink(target, inlineFormulaSpans(value, value.text.length, [])), true);
});

test('the Markdown span uses the Android accent in both color modes only for actionable links', () => {
  const base = new URL('../../../entry/src/main/', import.meta.url);
  const source = readFileSync(new URL('ets/ui/eta/markdown/MarkdownText.ets', base), 'utf8');
  assert.ok(source.includes("this.isLink(span)?$r('app.color.pang_accent')"));
  for (const mode of ['base', 'dark']) {
    const palette = JSON.parse(readFileSync(new URL('resources/' + mode + '/element/pang_color.json', base), 'utf8'));
    const colors: {name: string, value: string}[] = palette.color;
    const roles = new Map(colors.map(entry => [entry.name, entry.value] as const));
    assert.ok(roles.has('pang_accent'));
    assert.notEqual(roles.get('pang_accent'), roles.get('pang_text_primary'));
  }
});
