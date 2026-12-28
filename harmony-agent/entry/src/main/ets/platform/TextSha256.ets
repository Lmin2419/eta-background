import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { util } from '@kit.ArkTS';
import { EMPTY_SHA256 } from '../core/emptySha256';

/** 文字的 SHA-256，小写十六进制。要算文字的校验值都用这个，不要各写一份。 */
export async function textSha256(text: string): Promise<string> {
  if (!text) return EMPTY_SHA256; // 空内容不碰任何系统接口
  const data = new util.TextEncoder().encodeInto(text);
  const digest = cryptoFramework.createMd('SHA256');
  await digest.update({ data });
  const bytes = (await digest.digest()).data;
  let hex = '';
  for (let i = 0; i < bytes.length; i++) hex += bytes[i].toString(16).padStart(2, '0');
  return hex;
}
