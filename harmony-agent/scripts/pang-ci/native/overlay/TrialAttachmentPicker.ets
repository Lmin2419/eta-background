// 仅在独立安装的验收副本模拟选择器。返回的是本次安装里的文件，附件入库、解压和分享仍走正式代码。
import { fileIo, fileUri, picker } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { util } from '@kit.ArkTS';
import { WorkspaceStore } from './WorkspaceStore';
import { whitePng } from '../core/pang/media/imagePreviewFixture';
import { trialSkillZip } from './TrialSkillZip';
import { utf8Bytes } from './Utf8';

// Same v3 input as previewController, read as a file by CharacterFiles.ets.
const nova = '{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"Nova","creator":"Field Notes",' +
  '"description":"Your guide through the night sky.","first_mes":"Welcome aboard.","personality":"{{unknown}}",' +
  '"scenario":"<p>At the observatory</p>","extensions":{"scripts":["unsupported"],"regex":true},' +
  '"alternate_greetings":["Look up!"],"tags":["Astronomy"]}}';

export class TrialAttachmentPicker {
  private dir: string;
  private mode: string;
  constructor(dir: string, mode: string) {
    this.dir = dir;
    this.mode = mode;
  }

  async prepare(): Promise<void> {
    if (this.mode === 'folder') {
      const files = new WorkspaceStore(this.dir);
      if ((await files.list()).length) throw Error('expected an empty workspace');
      await files.write('notes.md', 'Synthetic attachment text.');
      return;
    }
    const photo = this.mode === 'photo' || this.mode === 'portrait';
    if (!photo && this.mode !== 'skill' && this.mode !== 'character') throw Error('unknown picker');
    const name = photo ? '/image.png' : this.mode === 'skill' ? '/timer.zip' : '/nova.json';
    const bytes = this.mode === 'character' ? utf8Bytes(nova) :
      new util.Base64Helper().decodeSync(photo ? whitePng : trialSkillZip);
    const dest = this.dir + name;
    if (fileIo.accessSync(dest)) throw Error('unexpected prior file');
    const file = fileIo.openSync(dest, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.NOFOLLOW);
    try {
      if (fileIo.writeSync(file.fd, bytes.slice().buffer) !== bytes.length) throw Error('incomplete sample');
      fileIo.fsyncSync(file.fd);
    } finally { fileIo.closeSync(file); }
  }

  folder(options: picker.DocumentSelectOptions): string[] {
    if (this.mode !== 'folder' || options.selectMode !== picker.DocumentSelectMode.FOLDER ||
      options.maxSelectNumber !== 1) throw Error('unexpected folder options');
    return ['file://docs/workspace'];
  }

  photos(options: photoAccessHelper.PhotoSelectOptions): string[] {
    if ((this.mode !== 'photo' && this.mode !== 'portrait') || options.MIMEType !== photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE ||
      options.maxSelectNumber !== (this.mode === 'portrait' ? 1 : 8)) throw Error('unexpected photo options');
    return ['file://media/Photo/1/image.png'];
  }

  character(options: picker.DocumentSelectOptions): string[] {
    if (this.mode !== 'character' || options.maxSelectNumber !== 1) throw Error('unexpected character options');
    return ['file://docs/nova.json'];
  }

  skill(options: picker.DocumentSelectOptions): string[] {
    if (this.mode !== 'skill' || options.maxSelectNumber !== 1 ||
      options.fileSuffixFilters?.join(',') !== 'ZIP, PNG, JPEG|.zip,.png,.jpg,.jpeg') throw Error('unexpected skill options');
    return ['file://docs/timer.zip'];
  }

  resolve(uri: string): string {
    if (this.mode === 'folder') {
      const dir = this.dir + '/workspace';
      const note = dir + '/notes.md';
      if (uri === 'file://docs/workspace') return dir;
      if (uri === 'file://docs/workspace/notes.md' || uri === note || uri === fileUri.getUriFromPath(note)) return note;
    } else if (this.mode === 'character' && uri === 'file://docs/nova.json') {
      return this.dir + '/nova.json';
    } else if ((this.mode === 'photo' || this.mode === 'portrait') && uri === 'file://media/Photo/1/image.png') {
      return this.dir + '/image.png';
    } else if (this.mode === 'skill' && uri === 'file://docs/timer.zip') {
      return this.dir + '/timer.zip';
    }
    throw Error('unexpected selection');
  }
}
