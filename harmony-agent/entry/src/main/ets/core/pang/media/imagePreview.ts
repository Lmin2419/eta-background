// Offline only for FoundationPreview. No system picker, file writes, network or credentials.
import { ImageStudio } from './imageGen';
export function previewImageStudio(profiles?:import('../../profiles').ProfileRepository):ImageStudio {
  const unsupported=async():Promise<never>=>{throw Error('此预览不连接外部服务');};
  let metadata='',id=0;
  return new ImageStudio({read:async()=>metadata,write:async data=>{metadata=data;}},
    {get:unsupported,put:unsupported,remove:unsupported},
    {request:unsupported,download:unsupported,save:unsupported,uri:()=>'',remove:unsupported,
      reference:unsupported,export:unsupported,cancel(){}},()=>String(++id),profiles);
}
