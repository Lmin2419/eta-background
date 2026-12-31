// 手机操作接到真机上的部分：连接部件、存储、图片、离开 PANG 时保持运行、闪控球。
// 后台任务用 dataTransfer：操作期间一直在和手机的调试服务来回通信，通知里写的就是真实进行到的那一步。
// 不碰定位、不放音乐；系统收回就算了，不重新申请。
import { abilityAccessCtrl, bundleManager, common, Want, wantAgent } from '@kit.AbilityKit';
import { floatingBall } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { backgroundTaskManager } from '@kit.BackgroundTasksKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { image } from '@kit.ImageKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { socket } from '@kit.NetworkKit';
import { notificationManager } from '@kit.NotificationKit';
import { EndpointStore, LinkChannel, PhoneLink } from '../core/pang/phone/phoneLink';
import { ShellSaid } from '../core/pang/phone/harmonyScreen';
import { KeepRunning, PhoneWork, SafetyDocument, SafetyStore } from '../core/pang/phone/phoneWork';
import { maskPixels, ReviewArchive, ReviewDisk, ReviewFile } from '../core/pang/phone/screenReview';
import { GrayPicture, PictureCodec, PICTURE_WIDTH, SEND_EDGE, SEND_QUALITY, SentPicture } from '../core/pang/phone/screenPicture';
import { StepWords } from '../core/pang/phone/screenLoop';
import { DatabaseDocumentStorage, RuntimeDatabase } from './RuntimeStorage';
import { hdcCommand, nativeHdcAvailable, quote, startHdc } from './HdcConnectionTransport';

function said(error: Object): string {
  const e = error as BusinessError;
  return (e.code ? String(e.code) + ' ' : '') + String(e.message || '').slice(0, 120);
}

const DISCOVERY = 'OHOS HDC', DISCOVERY_PORT = 8710;

class HdcLinkChannel implements LinkChannel {
  readonly available: boolean = nativeHdcAvailable();
  private context: common.UIAbilityContext;
  private sequence: number = 0;
  constructor(context: common.UIAbilityContext) { this.context = context; }
  async connect(target: string): Promise<string> {
    await startHdc(this.context);
    return hdcCommand('tconn ' + target, '', 20000);
  }
  async drop(target: string): Promise<void> { await hdcCommand('tconn ' + target + ' -remove', '', 5000); }
  identity(target: string): Promise<string> { return hdcCommand('shell id', target, 15000); }
  async run(target: string, command: string, timeoutMs: number): Promise<ShellSaid> {
    const marker = '__PANG_PHONE_' + String(++this.sequence) + '__';
    const wrapped = '(\n' + command + '\n)\npang_rc=$?\nprintf "\\n' + marker + '%s\\n" "$pang_rc"';
    const output = await hdcCommand('shell sh -c ' + quote(wrapped), target, timeoutMs);
    const at = output.lastIndexOf('\n' + marker);
    // 没有收尾标记，说明命令没跑完或根本没送到，不能当成成功。
    if (at < 0) throw new Error('connection interrupted');
    const answer: ShellSaid = { code: Number(output.slice(at + marker.length + 1).trim()), text: output.slice(0, at) };
    return answer;
  }
  /** 只问这台手机自己，不向局域网广播，免得连到别人的设备上。手机把端口回答到来源地址的 8710，所以先占住本机的 8710。 */
  async findPort(): Promise<number> {
    const udp: socket.UDPSocket = socket.constructUDPSocketInstance();
    let timer: number = -1;
    try {
      await udp.bind({ address: '127.0.0.1', port: DISCOVERY_PORT, family: 1 });
      return await new Promise<number>((resolve: (port: number) => void, reject: (error: Error) => void): void => {
        timer = setTimeout((): void => { resolve(0); }, 1000);
        udp.on('message', (value: socket.SocketMessageInfo): void => {
          if (!value.remoteInfo.address.startsWith('127.')) return;
          const found = /^OHOS HDC-(\d{1,5})/.exec(util.TextDecoder.create('utf-8').decodeToString(new Uint8Array(value.message)));
          if (found !== null) resolve(Number(found[1]));
        });
        udp.send({ data: DISCOVERY, address: { address: '127.0.0.2', port: DISCOVERY_PORT, family: 1 } })
          .catch((error: Object): void => { reject(new Error(said(error))); });
      });
    } catch (error) {
      console.info('[phone] port lookup: ' + said(error as Object));
      return 0;
    } finally {
      if (timer >= 0) clearTimeout(timer);
      try { udp.off('message'); } catch (_) {}
      await udp.close().catch((): void => {});
    }
  }
}

class DatabaseEndpoint implements EndpointStore {
  private storage: DatabaseDocumentStorage;
  constructor(storage: DatabaseDocumentStorage) { this.storage = storage; }
  async read(): Promise<string> { return this.storage.read(); }
  async write(endpoint: string): Promise<void> { await this.storage.write(endpoint); }
}
class DatabaseSafety implements SafetyStore {
  private db: RuntimeDatabase;
  constructor(db: RuntimeDatabase) { this.db = db; }
  private of(name: SafetyDocument): DatabaseDocumentStorage { return new DatabaseDocumentStorage(this.db, 'phone_' + name); }
  async read(name: SafetyDocument): Promise<Object | undefined> {
    const raw = await this.of(name).read();
    return raw ? JSON.parse(raw) as Object : undefined;
  }
  async write(name: SafetyDocument, value: Object): Promise<void> { await this.of(name).write(JSON.stringify(value)); }
}

interface Pixels { width: number; height: number; data: Uint8Array }
/** 截图是 data 地址；按长边或宽度缩小后取像素。 */
async function pixelsOf(url: string, edge: number, width: number): Promise<Pixels> {
  const bytes = await new util.Base64Helper().decode(url.slice(url.indexOf(',') + 1));
  const source = image.createImageSource(bytes.buffer as ArrayBuffer);
  try {
    const size = (await source.getImageInfo()).size;
    const scale = width > 0 ? width / size.width : Math.min(1, edge / Math.max(size.width, size.height));
    const w = Math.max(1, Math.round(size.width * scale)), h = Math.max(1, Math.round(size.height * scale));
    const map = await source.createPixelMap({ desiredSize: { width: w, height: h }, desiredPixelFormat: image.PixelMapFormat.RGBA_8888 });
    try {
      const data = new ArrayBuffer(w * h * 4);
      await map.readPixelsToBuffer(data);
      const out: Pixels = { width: w, height: h, data: new Uint8Array(data) };
      return out;
    } finally { await map.release(); }
  } finally { await source.release(); }
}
async function jpeg(pixels: Pixels, quality: number): Promise<string> {
  const map = await image.createPixelMap(pixels.data.buffer as ArrayBuffer, { size: { width: pixels.width, height: pixels.height },
    srcPixelFormat: image.PixelMapFormat.RGBA_8888, pixelFormat: image.PixelMapFormat.RGBA_8888, alphaType: image.AlphaType.OPAQUE });
  const packer = image.createImagePacker();
  try {
    const packed = await packer.packToData(map, { format: 'image/jpeg', quality: quality });
    return 'data:image/jpeg;base64,' + await new util.Base64Helper().encodeToString(new Uint8Array(packed));
  } finally { await packer.release(); await map.release(); }
}
class DevicePictures implements PictureCodec {
  async gray(url: string): Promise<GrayPicture | undefined> {
    const small = await pixelsOf(url, 0, PICTURE_WIDTH), gray = new Uint8Array(small.width * small.height);
    for (let i = 0, at = 0; i < gray.length; i++, at += 4) gray[i] = (small.data[at] * 77 + small.data[at + 1] * 150 + small.data[at + 2] * 29) >> 8;
    const out: GrayPicture = { width: small.width, height: small.height, gray: gray };
    return out;
  }
  /** 长边缩小、右边或下边补黑成正方形：各家模型认位置都按整张图算。 */
  async light(url: string): Promise<SentPicture> {
    try {
      const small = await pixelsOf(url, SEND_EDGE, 0), side = Math.max(small.width, small.height), data = new Uint8Array(side * side * 4);
      for (let i = 3; i < data.length; i += 4) data[i] = 255;
      for (let y = 0; y < small.height; y++) data.set(small.data.subarray(y * small.width * 4, (y + 1) * small.width * 4), y * side * 4);
      const square: Pixels = { width: side, height: side, data: data };
      const out: SentPicture = { image: await jpeg(square, SEND_QUALITY), across: side / small.width, down: side / small.height };
      return out;
    } catch (error) {
      console.error('[phone] picture: ' + said(error as Object));
      const plain: SentPicture = { image: url, across: 1, down: 1 };
      return plain;
    }
  }
}
/** 复盘用的小图：打成马赛克、盖住文字，原图不落盘。 */
async function masked(url: string, boxes: number[][], width: number, height: number): Promise<string | undefined> {
  const small = await pixelsOf(url, 360, 0);
  maskPixels(small.data, small.width, small.height, boxes, width > 0 ? width : small.width, height > 0 ? height : small.height);
  return jpeg(small, 70);
}
class ReviewFolder implements ReviewDisk {
  private root: string;
  constructor(root: string) { this.root = root; }
  private path(name: string): string {
    if (!/^(done-)?run\d+-\d+\.json$/.test(name)) throw new Error('unexpected file');
    return this.root + '/' + name;
  }
  async list(): Promise<ReviewFile[]> {
    if (!fs.accessSync(this.root)) return [];
    const files: ReviewFile[] = [];
    for (const name of await fs.listFile(this.root)) {
      if (!/^(done-)?run\d+-\d+\.json$/.test(name)) continue;
      const stat = await fs.stat(this.root + '/' + name);
      files.push({ name: name, bytes: stat.size, at: stat.mtime * 1000 });
    }
    return files;
  }
  read(name: string): Promise<string> { return fs.readText(this.path(name)); }
  async write(name: string, text: string): Promise<void> {
    if (!fs.accessSync(this.root)) await fs.mkdir(this.root);
    const path = this.path(name), file = await fs.open(path + '.tmp', fs.OpenMode.CREATE | fs.OpenMode.TRUNC | fs.OpenMode.READ_WRITE);
    try { await fs.write(file.fd, text); } finally { await fs.close(file); }
    await fs.rename(path + '.tmp', path);
  }
  async remove(name: string): Promise<void> { await fs.unlink(this.path(name)); }
}
async function smaller(url: string): Promise<string> { return jpeg(await pixelsOf(url, SEND_EDGE, 0), SEND_QUALITY); }

/** 闪控球要华为单独批准的权限；安装包里没有这项权限时什么都不做。 */
class PhoneBall {
  private context: common.UIAbilityContext;
  private ball: floatingBall.FloatingBallController | undefined = undefined;
  constructor(context: common.UIAbilityContext) { this.context = context; }
  private allowed(): boolean {
    try {
      const token = bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION).appInfo.accessTokenId;
      return abilityAccessCtrl.createAtManager().checkAccessTokenSync(token, 'ohos.permission.USE_FLOAT_BALL') === abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED &&
        floatingBall.isFloatingBallEnabled();
    } catch (_) { return false; }
  }
  private params(text: string): floatingBall.FloatingBallParams {
    const params: floatingBall.FloatingBallParams = { template: floatingBall.FloatingBallTemplate.NORMAL, title: 'PANG', content: text.slice(0, 16) };
    return params;
  }
  private clicked = (): void => {
    const want: Want = { bundleName: this.context.abilityInfo.bundleName, abilityName: this.context.abilityInfo.name };
    this.ball?.restoreMainWindow(want).catch((error: Object): void => { console.error('[phone] ball back: ' + said(error)); });
  };
  async show(text: string): Promise<void> {
    if (this.ball !== undefined || !this.allowed()) return;
    try {
      const ball = await floatingBall.create({ context: this.context });
      this.ball = ball;
      ball.on('click', this.clicked);
      await ball.startFloatingBall(this.params(text));
    } catch (error) { console.error('[phone] ball: ' + said(error as Object)); this.ball = undefined; }
  }
  say(text: string): void {
    this.ball?.updateFloatingBall(this.params(text)).catch((error: Object): void => { console.error('[phone] ball text: ' + said(error)); });
  }
  async hide(): Promise<void> {
    const ball = this.ball;
    this.ball = undefined;
    if (ball === undefined) return;
    try { ball.off('click', this.clicked); } catch (_) {}
    await ball.stopFloatingBall().catch((error: Object): void => { console.error('[phone] ball close: ' + said(error)); });
  }
}

/** 操作别的应用时 PANG 在后台：先要长时任务，没给就退回系统给的短时任务。 */
class PhoneKeepRunning implements KeepRunning {
  private context: common.UIAbilityContext;
  private ball: PhoneBall;
  private notificationId: number = -1;
  private shortId: number = -1;
  private title: string;
  private asked: boolean = false;
  constructor(context: common.UIAbilityContext) {
    this.context = context;
    this.ball = new PhoneBall(context);
    this.title = context.resourceManager.getStringSync($r('app.string.phone_work_title').id);
  }
  async start(): Promise<void> {
    await this.stop();
    try {
      if (!this.asked && !await notificationManager.isNotificationEnabled()) { this.asked = true; await notificationManager.requestEnableNotification(this.context); }
    } catch (error) { console.info('[phone] notification: ' + said(error as Object)); }
    try {
      const own = bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
      const agent = await wantAgent.getWantAgent({ wants: [{ bundleName: own.name, abilityName: 'EntryAbility' }],
        actionType: wantAgent.OperationType.START_ABILITY, requestCode: 41, actionFlags: [wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG] });
      this.notificationId = (await backgroundTaskManager.startBackgroundRunning(this.context, ['dataTransfer'], agent)).notificationId;
    } catch (error) {
      console.info('[phone] long task: ' + said(error as Object));
      try { this.shortId = backgroundTaskManager.requestSuspendDelay(this.title, (): void => { this.shortId = -1; }).requestId; }
      catch (short) { console.error('[phone] short task: ' + said(short as Object)); }
    }
    await this.ball.show(this.title);
  }
  say(text: string): void {
    if (text === '') return;
    this.ball.say(text);
    if (this.notificationId < 0) return;
    const data: Record<string, Object> = { 'title': this.title, 'fileName': text, 'progressValue': 0 };
    notificationManager.publish({
      id: this.notificationId, notificationSlotType: notificationManager.SlotType.LIVE_VIEW, template: { name: 'downloadTemplate', data: data },
      content: { notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_SYSTEM_LIVE_VIEW, systemLiveView: { typeCode: 8, title: this.title, text: text } },
    }).catch((error: Object): void => { console.info('[phone] progress: ' + said(error)); });
  }
  async stop(): Promise<void> {
    const task = this.notificationId, short = this.shortId;
    this.notificationId = -1; this.shortId = -1;
    await this.ball.hide();
    if (short >= 0) { try { backgroundTaskManager.cancelSuspendDelay(short); } catch (_) {} }
    if (task >= 0) await backgroundTaskManager.stopBackgroundRunning(this.context).catch((error: Object): void => { console.info('[phone] stop: ' + said(error)); });
  }
}

export function createPhoneWork(context: common.UIAbilityContext, db: RuntimeDatabase, disabled: () => readonly string[]): PhoneWork {
  const text = (id: number, name: string): string => name === '' ? context.resourceManager.getStringSync(id) : context.resourceManager.getStringSync(id, name);
  const words: StepWords = (key: 'open' | 'type' | 'tap' | 'tap_plain' | 'long' | 'scroll' | 'back' | 'wait', name: string): string => {
    switch (key) {
      case 'open': return text($r('app.string.trace_operate_open').id, name);
      case 'type': return text($r('app.string.trace_operate_type').id, '');
      case 'tap': return text($r('app.string.trace_operate_tap').id, name);
      case 'tap_plain': return text($r('app.string.trace_operate_tap_plain').id, '');
      case 'long': return text($r('app.string.trace_operate_long').id, name);
      case 'scroll': return text($r('app.string.trace_operate_scroll').id, '');
      case 'back': return text($r('app.string.trace_operate_back').id, '');
      default: return text($r('app.string.trace_operate_wait').id, '');
    }
  };
  let work: PhoneWork | undefined = undefined;
  const link = new PhoneLink(new HdcLinkChannel(context), new DatabaseEndpoint(new DatabaseDocumentStorage(db, 'phone_link')), (): void => { work?.linkChanged(); });
  const made = new PhoneWork({
    link: link, store: new DatabaseSafety(db), keep: new PhoneKeepRunning(context), ownBundle: context.abilityInfo.bundleName,
    pictures: new DevicePictures(), shrink: smaller, mask: masked,
    reviews: new ReviewArchive(new ReviewFolder(context.filesDir + '/screen-reviews')), words: words, disabled: disabled,
    stepText: (step: number, what: string): string => context.resourceManager.getStringSync($r('app.string.trace_operate_step').id, step, what),
  });
  work = made;
  return made;
}
