// Previewer-only saved catalog. The real add, discovery, dispatch and repository
// paths share one in-memory channel. No URL is opened and no device data is read.
import { FoundationController } from '../../foundation/controller';
import { McpTransport } from '../../eta/mcp/mcpHttpClient';
import { McpUiStore } from '../../eta/mcp/mcpUiStore';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { LocalMcp } from './localMcp';

export async function seedSavedMcp(controller:FoundationController):Promise<void>{
  const repository=controller.ports.mcp;
  if(!repository)throw Error('MISSING_PREVIEW_REPOSITORY');
  let index=0,synthetic='',dispatch:((raw:string)=>Promise<string>)|undefined;
  const local=new LocalMcp({read:async()=>'',write:async()=>{}},{
    put:async(_key,value)=>{synthetic=value;},get:async()=>synthetic,remove:async()=>{synthetic='';}
  },()=>('preview-catalog-'+(++index)),{
    bind:async(_port,handle)=>{dispatch=handle;return {close:async()=>{dispatch=undefined;}};}
  },async()=>'preview');
  const endpoint='http://127.0.0.1:8790/mcp';
  const transport=():McpTransport=>({
    async exchange(req,receive){
      if(!dispatch||req.url!==endpoint||req.method!=='POST')throw Error('PREVIEW_OFFLINE');
      const lines=['POST /mcp HTTP/1.1','Host: 127.0.0.1:8790','Content-Length: '+utf8Size(req.body)];
      for(const [name,value] of Object.entries(req.headers))lines.push(name+': '+value);
      const result=await dispatch(lines.join('\r\n')+'\r\n\r\n'+req.body);
      const headers={'content-type':'application/json'};
      receive(result.slice(result.indexOf('\r\n\r\n')+4),headers);
      return {status:Number(result.split(' ')[1]),headers};
    },cancel(){},release(){}
  });
  const ui=new McpUiStore(repository,transport,()=>{});
  try{
    await local.configure(true,8790);
    ui.show('add');
    ui.draft('name','PANG Desktop');
    ui.draft('url',endpoint);
    ui.draft('token',synthetic);
    await ui.add();
    if(ui.snapshot().notice!=='added')throw Error('MISSING_PREVIEW_CATALOG');
  }finally{
    ui.close();
    await local.foreground(false);
    synthetic='';
  }
}
