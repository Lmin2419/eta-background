// Only used in a disposable acceptance build. Act like a document provider
// for one fresh, empty document. The app itself writes and reads all bytes.
import { fileIo, picker } from '@kit.CoreFileKit';

export class TrialBackupPicker {
  private path: string;
  private uri: string;
  private encrypted: boolean;
  private fresh: boolean;
  constructor(dir: string, encrypted: boolean, fresh: boolean) {
    const name = 'pang-trial-backup.eta-backup.' + (encrypted ? 'enc' : 'json');
    this.uri = 'file://docs/' + name;
    this.path = dir + '/' + name;
    this.encrypted = encrypted;
    this.fresh = fresh;
  }

  save(options: picker.DocumentSaveOptions): string[] {
    const names = options.newFileNames;
    if (!this.fresh || !names || names.length !== 1 ||
      !/^Eta-backup-[0-9]{8}-[0-9]{4}\.eta-backup\.(enc|json)$/.test(names[0]) ||
      !names[0].endsWith(this.encrypted ? '.enc' : '.json') || fileIo.accessSync(this.path)) {
      throw Error('unexpected backup destination');
    }
    this.fresh = false;
    const file = fileIo.openSync(this.path, fileIo.OpenMode.CREATE | fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.NOFOLLOW);
    fileIo.closeSync(file);
    return [this.uri];
  }

  select(options: picker.DocumentSelectOptions): string[] {
    if (this.fresh || options.maxSelectNumber !== 1 ||
      options.fileSuffixFilters?.join(',') !== '.json,.enc,.eta-backup' || fileIo.statSync(this.path).size <= 0) {
      throw Error('unexpected backup selection');
    }
    return [this.uri];
  }

  resolve(uri: string): string {
    if (this.fresh || uri !== this.uri) throw Error('unexpected backup document');
    return this.path;
  }
}
