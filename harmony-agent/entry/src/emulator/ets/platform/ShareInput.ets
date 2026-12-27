// Public OpenHarmony exposes plain Wants, without the proprietary ShareKit broker.
import { Want } from '@kit.AbilityKit';
import { ShareRecord } from '../../../main/ets/core/pang/shell/incomingShare';
export async function sharedRecords(want:Want):Promise<ShareRecord[]>{
  const records:ShareRecord[]=[];
  const text=want.parameters?.['ohos.want.params.text'],stream=want.parameters?.['ohos.want.params.stream'];
  if(typeof text==='string')records.push({text});
  if(want.uri)records.push({uri:want.uri,type:want.type});
  if(typeof stream==='string')records.push({uri:stream,type:want.type});
  if(Array.isArray(stream))for(const item of stream as Object[])if(typeof item==='string')records.push({uri:item,type:want.type});
  return records;
}
