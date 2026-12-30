// Disposable acceptance build only. Receive test data from the app without
// reading the system clipboard, opening the album or contacting a share target.
import { pasteboard } from '@kit.BasicServicesKit';
import { fileIo, fileUri } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';

export class SampleClipboard {
  private refused: boolean = false;
  async setData(data: pasteboard.PasteData): Promise<void> {
    // Read only the new, outgoing value. Never inspect clipboard contents.
    const rows = data.getPrimaryText().split('\n');
    if (data.getProperty().shareOption !== pasteboard.ShareOption.LOCALDEVICE ||
      rows.length !== 3 || (rows[0] !== '系统离线识别' && rows[0] !== '识别服务') || rows[1] !== '连不上' || !/^HarmonyOS( API [0-9]+)?$/.test(rows[2])) {
      throw Error('invalid local probe summary');
    }
    if (!this.refused) {
      this.refused = true;
      throw Error('sample clipboard unavailable');
    }
  }
}

export class SampleAlbum {
  private dir: string;
  private source: string = '';
  private cancelled: boolean = false;
  private saving: boolean = false;
  private refused: boolean = false;
  constructor(dir: string) { this.dir = dir; }

  private event(value: string): void {
    const target = fileIo.openSync(this.dir + '/pang-trial-image-event',
      fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.NOFOLLOW);
    try {
      if (fileIo.writeSync(target.fd, value) !== value.length) throw Error('short event');
    } finally { fileIo.closeSync(target); }
  }

  async showAssetsCreationDialog(sources: string[], options: photoAccessHelper.PhotoCreationConfig[]): Promise<string[]> {
    if (sources.length !== 1 || options.length !== 1 || options[0].fileNameExtension !== 'png' ||
      options[0].photoType !== photoAccessHelper.PhotoType.IMAGE || !/^PANG-[0-9]+-1$/.test(options[0].title || '')) {
      throw Error('unexpected image options');
    }
    const source = new fileUri.FileUri(sources[0]).path;
    const root = this.dir + '/generated-images/';
    if (!source.startsWith(root) || source.includes('..') ||
      source.slice(root.length).includes('/') || fileIo.statSync(source).size <= 0 ||
      (this.source && this.source !== source)) throw Error('unexpected generated image');
    this.source = source;
    if (!this.cancelled) {
      this.cancelled = true;
      this.event('cancelled');
      return [];
    }
    const target = this.dir + '/pang-trial-saved.png';
    if (fileIo.accessSync(target)) throw Error('duplicate output');
    fileIo.closeSync(fileIo.openSync(target, fileIo.OpenMode.CREATE | fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.NOFOLLOW));
    this.saving = true;
    return [fileUri.getUriFromPath(target)];
  }

  async release(): Promise<void> {
    if (!this.saving) return;
    this.saving = false;
    if (fileIo.statSync(this.dir + '/pang-trial-saved.png').size === fileIo.statSync(this.source).size) this.event('saved');
  }

  async share(uri: string): Promise<void> {
    if (!this.source || new fileUri.FileUri(uri).path !== this.source) throw Error('unexpected share');
    if (!this.refused) {
      this.refused = true;
      this.event('refused');
      throw Error('sample share unavailable');
    }
    const target = this.dir + '/pang-trial-shared.png';
    if (fileIo.accessSync(target)) throw Error('duplicate share');
    await fileIo.copyFile(this.source, target);
    this.event('shared');
  }
}
