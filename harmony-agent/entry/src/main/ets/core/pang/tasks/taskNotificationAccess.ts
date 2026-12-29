// Permission checks for ordinary PANG notifications and system reminders.
export const permissionNotice='请先在系统设置中允许 PANG 发送通知';
export function notificationFailure(error:unknown):string{
  const code=(error as {code?:number}|undefined)?.code;
  return code===201||code===1600004||error instanceof Error&&error.message==='disabled'
    ?permissionNotice:'NOTIFICATION_SERVICE';
}
export async function notificationAccess(userAction:boolean,check:()=>Promise<boolean>,request:()=>Promise<void>):Promise<boolean>{
  const enabled=await check();
  if(typeof enabled!=='boolean')throw Error('NOTIFICATION_SERVICE');
  if(enabled||!userAction)return enabled;
  await request();
  const after=await check();
  if(typeof after!=='boolean')throw Error('NOTIFICATION_SERVICE');
  return after;
}
