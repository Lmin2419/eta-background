// Run with node_modules/.bin/tsx tests/device/data/make-import-samples.ts /tmp/pang-import
// Only write fabricated source documents to a fresh folder, never app state or picker results.
import { mkdir, writeFile } from 'node:fs/promises';
import { resolve, join } from 'node:path';
import { createLocalImportFlowFixture } from '../../../entry/src/main/ets/pages/PangLocalImportFlowFixture';
import { zip } from '../../eta/support/skillFixture';

if (!process.argv[2]) throw Error('请指定一个新目录');
const target = resolve(process.argv[2]);
const picker = createLocalImportFlowFixture(true).controller.ports.testOnlyLocalImportInput!;
const many = await picker('chatgpt', () => true);
const pair = await picker('claude', () => true);
if (!many || !pair) throw Error('验收样本为空');
await mkdir(target);
const samples: [string, string|Uint8Array][] = [
  ['many.json', many], ['pair.json', pair], ['empty.json', ''], ['broken.json', '[{"mapping":'],
  ['many.zip', zip([['conversations.json', many]])]
];
for (const [name, data] of samples) await writeFile(join(target, name), data, {flag:'wx'});
