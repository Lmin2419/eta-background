// Permission checks for ordinary PANG notifications and system reminders.
export const permissionNotice='请先在系统设置中允许 PANG 发送通知';
export function notificationFailure(error:unknown):string{
  const code=(error as {code?:number}|undefined)?.code;
  return code===201||code===1600004||error instanceof Error&&error.message==='disabled'
    ?permissionNotice:'NOTIFICATION_SERVICE';
}
export function notificationEnabled(status:unknown):boolean{
  if(typeof status!=='boolean')throw Error('NOTIFICATION_SERVICE');
  return status;
}
export async function notificationAccess(userAction:boolean,check:()=>Promise<boolean>,request:()=>Promise<void>):Promise<boolean>{
  const enabled=notificationEnabled(await check());
  if(enabled||!userAction)return enabled;
  await request();
  return notificationEnabled(await check());
}
