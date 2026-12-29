// Adapted from app/src/main/kotlin/io/github/mangi/eta/ui/ask/AskActivity.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Want } from '@kit.AbilityKit';
import { systemShare } from '@kit.ShareKit';
import { ShareRecord } from '../../../main/ets/core/pang/shell/incomingShare';

// Only a plain text launch needs no broker. A file, stream or richer share must
// use the grants for this launch. Do not retry a rejected grant using raw paths.
export async function sharedRecords(want:Want):Promise<ShareRecord[]>{
  const parameters=want.parameters;
  const textKey='ohos.want.params.text';
  const plain=parameters?.[textKey];
  if(typeof plain==='string'&&!want.uri&&parameters&&Object.keys(parameters).length===1){
    return [{text:plain}];
  }
  const shared=await systemShare.getSharedData(want);
  const records:ShareRecord[]=[];
  for(const record of shared.getRecords()){
    try{
      const uri=record.uri||'';
      const content=record.content;
      const text=typeof content==='string'?content:'';
      if(record.utd==='general.hyperlink'&&/^https?:\/\//i.test(uri))records.push({text:uri});
      else records.push({uri,text,type:record.utd});
    }catch(_){
      // The card warns about this item without dropping readable siblings.
      records.push({});
    }
  }
  return records;
}
