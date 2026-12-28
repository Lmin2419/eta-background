import { util } from '@kit.ArkTS';

/** 文字转成 UTF-8 字节。系统碰到空文字返回 undefined（不是长度 0），一取长度就报错，所以都从这里转。 */
export function utf8Bytes(text: string): Uint8Array {
  return text ? new util.TextEncoder().encodeInto(text) : new Uint8Array(0);
}
