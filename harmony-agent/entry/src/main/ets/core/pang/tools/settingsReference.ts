// Preview-only inputs based on ui/app/SettingsPages36Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { previewController } from '../../foundation/previewFixture';
import { emptyMcpServer,mcpToEntity } from '../../eta/mcp/mcpTypes';
import { ProfileStorage } from '../../profiles';
import { emptyChildDocument,Subagents } from './subagents';

function memory(raw:string):ProfileStorage{
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}

export function settingsReferenceController(){
  const child=emptyChildDocument();
  child.settings.enabled=true;
  const server=emptyMcpServer('本地天气示例','https://weather.invalid',0);
  server.id='settings36';
  server.enabled=false;
  return previewController(false,undefined,{
    primaryModel:'GPT-6.1 Sol',
    subagents:new Subagents(memory(JSON.stringify(child))),
    mcpStorage:memory(JSON.stringify([mcpToEntity(server)]))
  });
}
