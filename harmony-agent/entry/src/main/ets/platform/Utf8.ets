import { util } from '@kit.ArkTS';

/** 文字转成 UTF-8 字节。系统碰到空文字返回 undefined（不是长度 0），一取长度就报错，所以都从这里转。 */
export function utf8Bytes(text: string): Uint8Array {
  return text ? new util.TextEncoder().encodeInto(text) : new Uint8Array(0);
}

/** The Linux Previewer mocks util.TextEncoder. Inject this encoder into
 * isolated previews only. The installed app uses utf8Bytes above. */
export function previewUtf8Bytes(text: string): Uint8Array {
  if (!text) return new Uint8Array(0);
  const escaped = encodeURIComponent(text);
  const bytes = new Uint8Array(escaped.length);
  let count = 0;
  for (let i = 0; i < escaped.length; i++) {
    if (escaped[i] === '%') {
      bytes[count++] = Number.parseInt(escaped.slice(i + 1, i + 3), 16);
      i += 2;
    } else {
      bytes[count++] = escaped.charCodeAt(i);
    }
  }
  return bytes.slice(0, count);
}
