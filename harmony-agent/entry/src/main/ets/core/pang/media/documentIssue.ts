// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type DocumentReason='invalid'|'encrypted'|'large'|'unsafe'|'range';
const messages:Record<DocumentReason,string>={
  invalid:'文档格式不符，请重新导出',encrypted:'请解锁后另存为无密码的副本',
  large:'文件太大或解压超限，请拆成 50 MB 以内的小文件',unsafe:'文档无法安全打开',range:'文档位置越界'
};

/** Only a reader-created category can cross the platform boundary. No device paths or upstream messages. */
export class DocumentIssue extends Error {
  constructor(readonly reason:DocumentReason){super(messages[reason]);}
}
