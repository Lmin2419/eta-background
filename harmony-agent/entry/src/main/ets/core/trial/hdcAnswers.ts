// PANG 原创代码（40 号工单第 1 步）。
// 连接库的回答都是文字，不抛异常。这里的原文取自 scripts/native-sources.json 固定的 developtools_hdc：
// server_for_client.cpp（Connect OK / repeat operation / Connect failed / E000004 / E001005）、
// daemon.cpp（E000002 等用户点允许，E000003 用户点了拒绝）。

/** `tconn` 的回答：连上了，或者本来就连着。 */
export function connectAccepted(output: string): boolean {
  return /connect ok|target is connected/i.test(output);
}

export type TrustAnswer = 'trusted' | 'waiting' | 'denied' | 'lost';

/** 连上以后执行 `id` 的回答：能拿到身份才算真的能用。 */
export function trustAnswer(output: string): TrustAnswer {
  if (/uid=\d+/.test(output)) return 'trusted';
  if (output.includes('E000003') || /denied the access/i.test(output)) return 'denied';
  if (/E000002|E000004|unauthorized|being established/i.test(output)) return 'waiting';
  return 'lost';
}

/** 报告里不留任何地址。 */
export function withoutAddresses(text: string): string {
  return text.replace(/\d{1,3}(?:\.\d{1,3}){3}(?::\d{1,5})?/g, '[地址]').replace(/\s+/g, ' ').trim().slice(0, 120);
}
