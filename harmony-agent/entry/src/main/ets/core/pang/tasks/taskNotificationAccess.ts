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

// The system settings return and visibility callbacks can overlap. A late IPC
// reply belongs to the view and refresh that requested it.
export class NotificationStatusReader {
  private revision=0;
  close():void{this.revision++;}
  async read(check:()=>Promise<boolean>,apply:(value:boolean|undefined)=>void):Promise<void>{
    const ticket=++this.revision;
    let value:boolean|undefined;
    try{value=notificationEnabled(await check());}catch(_){value=undefined;}
    if(ticket===this.revision)apply(value);
  }
}
