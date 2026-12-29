// ConversationShare.kt @ bc970716. Copyright © 2026 蛮吉 (Mangi-11).
export function canShareMarkdownName(name:string):boolean{
  return name.endsWith('.md')&&name.length>3&&!/[\/\\\0\r\n]/.test(name);
}
export function expiredShareFolder(name:string,now:number):boolean{
  const match=/^(\d{13})-[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.exec(name);
  return !!match&&Number(match[1])+24*60*60*1000<now;
}
