// DeviceModeScreensTest.storageCleanup @ bc970716. This file is copied into
// a disposable native build only. All inputs live in its private directories.
import { common, Want } from '@kit.AbilityKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';

export class TrialTaskStorage {
  private static folder: string = '';

  static start(context: common.UIAbilityContext, want: Want): void {
    TrialTaskStorage.folder = '';
    const seed = want.parameters?.pangSeed;
    const reopen = seed === 'no' && want.parameters?.pangTaskRead === 'storage';
    if (seed !== 'taskStorage' && !reopen) return;
    TrialTaskStorage.folder = context.filesDir;
    if (reopen) return;
    const files = context.filesDir;
    const sharing = context.cacheDir + '/long-images';
    const generated = files + '/generated-images';
    const evidence = files + '/evidence';
    for (const dir of [sharing, generated, evidence]) {
      if (!fs.accessSync(dir)) fs.mkdirSync(dir, true);
    }
    const id = '52000000-0000-4000-8000-000000000001';
    TrialTaskStorage.save(evidence + '/' + id + '.bin', new Uint8Array(256));
    const old = Date.now() - 7 * 60 * 60 * 1000;
    for (let i = 0; i < 2; i++) {
      const path = sharing + '/' + (old + i).toString() + '-' + id + '.png';
      TrialTaskStorage.save(path, TrialTaskStorage.png(153728));
      fs.utimes(path, old);
    }
    for (let i = 0; i < 3; i++) {
      TrialTaskStorage.save(generated + '/sample52-' + i.toString() + '.png',
        TrialTaskStorage.png(i === 0 ? 205056 : 204800));
    }
    TrialTaskStorage.records('logs', 4);
    TrialTaskStorage.records('crashes', 5);
  }

  private static save(path: string, bytes: Uint8Array): void {
    if (fs.accessSync(path)) throw Error('occupied storage sample');
    const file = fs.openSync(path, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.NOFOLLOW);
    try {
      if (fs.writeSync(file.fd, bytes.buffer) !== bytes.length) throw Error('short storage sample');
      fs.fsyncSync(file.fd);
    } finally { fs.closeSync(file); }
    if (fs.statSync(path).size !== bytes.length) throw Error('incorrect storage sample size');
  }

  // Same one-pixel sample as NativeBridge, with a valid ancillary tEXt chunk
  // so the real generated and temporary files have the Android byte counts.
  private static png(size: number): Uint8Array {
    const pixel = new util.Base64Helper().decodeSync('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=');
    const bytes = new Uint8Array(size);
    const at = pixel.length - 12;
    const view = new DataView(bytes.buffer);
    bytes.set(pixel.subarray(0, at));
    view.setUint32(at, size - pixel.length - 12, false);
    bytes.set([116, 69, 88, 116, 83, 105, 122, 101, 0], at + 4);
    bytes.fill(120, at + 13, size - 16);
    let crc = 0xffffffff;
    for (let i = at + 4; i < size - 16; i++) {
      crc ^= bytes[i];
      for (let bit = 0; bit < 8; bit++) crc = (crc >>> 1) ^ ((crc & 1) !== 0 ? 0xedb88320 : 0);
    }
    view.setUint32(size - 16, (crc ^ 0xffffffff) >>> 0, false);
    bytes.set(pixel.subarray(at), size - 12);
    return bytes;
  }

  // The emulator creates its own diagnostic events at launch. Isolate the
  // sample records from them without replacing the cleanup byte counter.
  private static path(kind: string): string {
    if (kind !== 'logs' && kind !== 'crashes') throw Error('unknown storage sample');
    return TrialTaskStorage.folder + '/pang-trial-' + kind + '.json';
  }

  private static records(kind: string, count: number): void {
    const length = 1024 * 300 * (count - 1) + 256;
    const rows: string[] = [];
    for (let i = 0; i < count; i++) rows.push(kind + '-' + i.toString());
    rows[0] += 'x'.repeat(length - JSON.stringify(rows).length);
    const bytes = new util.TextEncoder().encodeInto(JSON.stringify(rows));
    if (!bytes || bytes.byteLength !== length) throw Error('invalid sample records');
    TrialTaskStorage.save(TrialTaskStorage.path(kind), bytes);
  }

  static read(kind: string): string[] | undefined {
    if (!TrialTaskStorage.folder) return undefined;
    const path = TrialTaskStorage.path(kind);
    if (!fs.accessSync(path)) return [];
    return JSON.parse(fs.readTextSync(path)) as string[];
  }

  static clear(kind: string): void {
    if (TrialTaskStorage.folder) fs.unlinkSync(TrialTaskStorage.path(kind));
  }
}
