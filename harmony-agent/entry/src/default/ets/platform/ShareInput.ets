import { Want } from '@kit.AbilityKit';
import { systemShare } from '@kit.ShareKit';
import { ShareRecord } from '../../../main/ets/core/pang/shell/incomingShare';

// The system broker grants access to these records for this launch only.
export async function sharedRecords(want:Want):Promise<ShareRecord[]>{
  const shared=await systemShare.getSharedData(want);
  const records:ShareRecord[]=[];
  for(const record of shared.getRecords()){
    const uri=record.uri||'';
    const text=typeof record.content==='string'?record.content:'';
    if(record.utd==='general.hyperlink'&&/^https?:\/\//i.test(uri))records.push({text:uri});
    else records.push({uri,text,type:record.utd});
  }
  return records;
}
